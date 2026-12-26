package cc.thbwiki.reader.ui.screens.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Animation
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Brightness6
import androidx.compose.material.icons.rounded.FormatBold
import androidx.compose.material.icons.rounded.FormatSize
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import cc.thbwiki.reader.data.network.ThbWikiSiteConfig
import cc.thbwiki.reader.ui.components.WikiSegmentedItemContainer
import cc.thbwiki.reader.ui.navigation.ThbWikiLinkRouter
import cc.thbwiki.reader.ui.theme.ThemeColorSwatchRow

@Composable
internal fun SettingsAppearanceSection(
    themeMode: Int,
    onThemeModeChange: (Int) -> Unit,
    themeSeedIndex: Int,
    onThemeSeedChange: (Int) -> Unit,
    immersiveThemeEnabled: Boolean,
    onImmersiveThemeChange: (Boolean) -> Unit,
    fontScale: Float,
    onFontScaleChange: (Float) -> Unit,
    headingWeightOffset: Int,
    onHeadingWeightOffsetChange: (Int) -> Unit,
    bodyWeightOffset: Int,
    onBodyWeightOffsetChange: (Int) -> Unit,
    pageTransitionMode: Int,
    onPageTransitionModeChange: (Int) -> Unit,
    linkOpenMode: Int,
    onLinkOpenModeChange: (Int) -> Unit,
    linkModeFabEnabled: Boolean,
    onLinkModeFabEnabledChange: (Boolean) -> Unit,
    showHiddenCategories: Boolean,
    onShowHiddenCategoriesChange: (Boolean) -> Unit,
    isLoggedIn: Boolean,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var linkHandlingEnabled by remember {
        mutableStateOf(ThbWikiLinkRouter.isThbWikiLinkHandlingEnabled(context))
    }
    DisposableEffect(lifecycleOwner, context) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                linkHandlingEnabled = ThbWikiLinkRouter.isThbWikiLinkHandlingEnabled(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val totalItems = 10

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        SettingsSectionHeader(title = "外观与阅读")

        SettingsGroupedContainer {
            // 0. Dark / Light / System mode
            SettingsConnectedChoiceSegmentedRow(
                title = "深浅色模式",
                options = listOf("跟随系统", "浅色", "深色"),
                selectedIndex = themeMode.coerceIn(0, 2),
                onSelect = onThemeModeChange,
                leadingIcon = Icons.Rounded.Brightness6,
                index = 0,
                count = totalItems
            )

            // 1. Theme color swatches
            WikiSegmentedItemContainer(
                index = 1,
                count = totalItems,
                containerColor = MaterialTheme.colorScheme.surfaceContainerLow
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 13.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Palette,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(20.dp)
                        )
                        Text(
                            text = "主题色",
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                    ThemeColorSwatchRow(
                        selectedIndex = themeSeedIndex,
                        onSelect = onThemeSeedChange
                    )
                }
            }

            // 2. Immersive article hero palette
            SettingsSwitchSegmentedRow(
                title = "沉浸主题",
                supportingText = "有头图时提取主色作为词条主题色",
                leadingIcon = Icons.Rounded.AutoAwesome,
                checked = immersiveThemeEnabled,
                onCheckedChange = onImmersiveThemeChange,
                index = 2,
                count = totalItems
            )

            // 3. Reading font scale
            WikiSegmentedItemContainer(
                index = 3,
                count = totalItems,
                containerColor = MaterialTheme.colorScheme.surfaceContainerLow
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.FormatSize,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(20.dp)
                        )
                        Text(
                            text = "阅读字号",
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.weight(1f)
                        )
                        Text(
                            text = "${(fontScale * 100).toInt()}%",
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                    Slider(
                        value = fontScale.coerceIn(0.85f, 1.35f),
                        onValueChange = onFontScaleChange,
                        valueRange = 0.85f..1.35f,
                        steps = 9
                    )
                }
            }

            // 4. Font weight mapping (heading + body)
            val headingWeightLabels = listOf("纤细", "偏细", "标准", "偏粗")
            val bodyWeightLabels = listOf("偏细", "标准", "偏粗")
            SettingsConnectedChoiceSegmentedRow(
                title = "标题字重",
                options = headingWeightLabels,
                selectedIndex = (headingWeightOffset.coerceIn(-2, 1) + 2),
                onSelect = { idx -> onHeadingWeightOffsetChange(idx - 2) },
                leadingIcon = Icons.Rounded.FormatBold,
                index = 4,
                count = totalItems
            )
            SettingsConnectedChoiceSegmentedRow(
                title = "正文字重",
                options = bodyWeightLabels,
                selectedIndex = (bodyWeightOffset.coerceIn(-1, 1) + 1),
                onSelect = { idx -> onBodyWeightOffsetChange(idx - 1) },
                leadingIcon = Icons.Rounded.FormatBold,
                index = 5,
                count = totalItems
            )

            // 6. Page transition mode (1 = CrossActivity, 0 = SharedAxisX, 2 = Crossfade)
            val transitionModes = listOf(1, 0, 2)
            SettingsConnectedChoiceSegmentedRow(
                title = "页面转场与预测返回",
                options = listOf("CrossActivity", "SharedAxisX", "Crossfade"),
                selectedIndex = transitionModes.indexOf(pageTransitionMode.coerceIn(0, 2)).coerceAtLeast(0),
                onSelect = { idx -> onPageTransitionModeChange(transitionModes[idx]) },
                leadingIcon = Icons.Rounded.Animation,
                index = 6,
                count = totalItems
            )

            // 7. Article link open mode + floating switcher
            SettingsConnectedChoiceSegmentedRow(
                title = "词条链接打开方式",
                options = listOf("新页面打开", "原页面打开"),
                selectedIndex = linkOpenMode.coerceIn(0, 1),
                onSelect = onLinkOpenModeChange,
                leadingIcon = Icons.Rounded.Layers,
                index = 7,
                count = totalItems
            )
            SettingsSwitchSegmentedRow(
                title = "链接打开方式悬浮球",
                supportingText = "阅读页显示可拖动切换按钮，长按可归位",
                leadingIcon = Icons.Rounded.TouchApp,
                checked = linkModeFabEnabled,
                onCheckedChange = onLinkModeFabEnabledChange,
                index = 8,
                count = totalItems
            )

            // 9. Remote synced option: showhiddencats
            SettingsSwitchSegmentedRow(
                title = "显示隐藏分类",
                supportingText = if (isLoggedIn) {
                    "词条底部展示隐藏维护分类（账号同步）"
                } else {
                    "登录后同步至 THBWiki 账号"
                },
                leadingIcon = Icons.Rounded.Visibility,
                checked = showHiddenCategories,
                onCheckedChange = onShowHiddenCategoriesChange,
                enabled = isLoggedIn,
                index = 9,
                count = totalItems
            )
        }

        // System default link handling row
        val hostLabel = ThbWikiSiteConfig.PRIMARY_HOST
        val linkSubtitle = when (linkHandlingEnabled) {
            true -> "已接管 $hostLabel 链接"
            false -> "在系统设置中勾选 $hostLabel 即可直达词条"
            null -> "点击外部链接或浏览器分享可打开对应词条"
        }
        val linkBadge = when (linkHandlingEnabled) {
            true -> "已开启"
            false -> "去设置"
            null -> "设置"
        }
        SettingsGroupedContainer {
            SettingsActionSegmentedRow(
                title = "接管网页链接",
                supportingText = linkSubtitle,
                leadingIcon = Icons.AutoMirrored.Rounded.OpenInNew,
                iconTint = if (linkHandlingEnabled == true) {
                    MaterialTheme.colorScheme.secondary
                } else {
                    MaterialTheme.colorScheme.primary
                },
                trailingContent = {
                    Surface(
                        shape = CircleShape,
                        color = if (linkHandlingEnabled == true) {
                            MaterialTheme.colorScheme.secondaryContainer
                        } else {
                            MaterialTheme.colorScheme.primaryContainer
                        }
                    ) {
                        Text(
                            text = linkBadge,
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = if (linkHandlingEnabled == true) {
                                MaterialTheme.colorScheme.onSecondaryContainer
                            } else {
                                MaterialTheme.colorScheme.onPrimaryContainer
                            },
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                        )
                    }
                },
                onClick = { ThbWikiLinkRouter.openAppLinkSettings(context) },
                index = 0,
                count = 1
            )
        }
    }
}
