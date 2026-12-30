package cc.thbwiki.reader.ui.screens.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Animation
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.FormatBold
import androidx.compose.material.icons.outlined.FormatSize
import androidx.compose.material.icons.outlined.Layers
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.TouchApp
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material3.Icon
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.rememberSliderState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import cc.thbwiki.reader.data.network.ThbWikiSiteConfig
import cc.thbwiki.reader.ui.navigation.ThbWikiLinkRouter
import cc.thbwiki.reader.ui.theme.ThemeColorSwatchRow

private val HEADING_WEIGHT_LABELS = listOf("纤细", "偏细", "标准", "偏粗")
private val BODY_WEIGHT_LABELS = listOf("偏细", "标准", "偏粗")
private val TRANSITION_MODES = listOf(1, 0, 2)
private val TRANSITION_LABELS = listOf("CrossActivity", "SharedAxisX", "Crossfade")
private val LINK_OPEN_LABELS = listOf("新页面", "当前页面")

@Composable
internal fun SettingsAppearanceSubScreen(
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
    snackbarHostState: SnackbarHostState,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = rememberSettingsNeuralColors()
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

    NeuralSettingsPageScaffold(
        title = "外观与阅读",
        onBack = onBack,
        snackbarHostState = snackbarHostState,
        modifier = modifier
    ) {
        item(key = "appearance_display_section") {
            Column(modifier = Modifier.fillMaxWidth()) {
                NeuralSettingsSectionLabel("显示与排版")
                NeuralSettingsCard {
                    // Theme seed color row
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 18.dp, vertical = 15.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Outlined.Palette,
                                contentDescription = null,
                                tint = colors.iconTint,
                                modifier = Modifier.size(22.dp)
                            )
                            Spacer(Modifier.width(16.dp))
                            Text(
                                text = "主题色",
                                fontSize = 16.sp,
                                color = colors.titleText
                            )
                        }
                        ThemeColorSwatchRow(
                            selectedIndex = themeSeedIndex,
                            onSelect = onThemeSeedChange
                        )
                    }

                    NeuralSettingsDivider()

                    NeuralSettingsSwitchRow(
                        title = "沉浸主题",
                        subtitle = "词条包含头图时，提取主色作为页面主题",
                        leadingIcon = Icons.Outlined.AutoAwesome,
                        checked = immersiveThemeEnabled,
                        onCheckedChange = onImmersiveThemeChange
                    )

                    NeuralSettingsDivider()

                    // Font scale slider
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 18.dp, vertical = 14.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.FormatSize,
                                contentDescription = null,
                                tint = colors.iconTint,
                                modifier = Modifier.size(22.dp)
                            )
                            Spacer(Modifier.width(16.dp))
                            Text(
                                text = "阅读字号",
                                fontSize = 16.sp,
                                color = colors.titleText,
                                modifier = Modifier.weight(1f)
                            )
                            Text(
                                text = "${(fontScale * 100).toInt()}%",
                                fontSize = 14.5.sp,
                                fontWeight = FontWeight.Medium,
                                color = colors.subtitleText
                            )
                        }
                        val clampedScale = fontScale.coerceIn(0.85f, 1.35f)
                        val fontSliderState = rememberSliderState(
                            value = clampedScale,
                            steps = 9,
                            trackRange = 0.85f..1.35f
                        )
                        LaunchedEffect(clampedScale) {
                            if (!fontSliderState.isDragging && fontSliderState.value != clampedScale) {
                                fontSliderState.value = clampedScale
                            }
                        }
                        Slider(
                            state = fontSliderState,
                            onValueChange = { next ->
                                fontSliderState.value = next
                                onFontScaleChange(next)
                            },
                            colors = SliderDefaults.colors(
                                thumbColor = colors.accent,
                                activeTrackColor = colors.accent
                            )
                        )
                    }

                    NeuralSettingsDivider()

                    NeuralSettingsPickerRow(
                        title = "标题字重",
                        options = HEADING_WEIGHT_LABELS,
                        selectedIndex = (headingWeightOffset.coerceIn(-2, 1) + 2),
                        onSelect = { idx -> onHeadingWeightOffsetChange(idx - 2) },
                        leadingIcon = Icons.Outlined.FormatBold
                    )

                    NeuralSettingsDivider()

                    NeuralSettingsPickerRow(
                        title = "正文字重",
                        options = BODY_WEIGHT_LABELS,
                        selectedIndex = (bodyWeightOffset.coerceIn(-1, 1) + 1),
                        onSelect = { idx -> onBodyWeightOffsetChange(idx - 1) },
                        leadingIcon = Icons.Outlined.FormatBold
                    )
                }
            }
        }

        item(key = "appearance_browsing_section") {
            val hostLabel = ThbWikiSiteConfig.PRIMARY_HOST
            val linkSubtitle = when (linkHandlingEnabled) {
                true -> "已接管 $hostLabel 链接"
                false -> "管理设备默认应用，以在应用内打开 $hostLabel 链接"
                null -> "管理设备默认应用，以在应用内打开相关词条链接"
            }

            Column(modifier = Modifier.fillMaxWidth()) {
                NeuralSettingsSectionLabel("浏览与链接")
                NeuralSettingsCard {
                    NeuralSettingsPickerRow(
                        title = "页面转场",
                        options = TRANSITION_LABELS,
                        selectedIndex = TRANSITION_MODES.indexOf(pageTransitionMode.coerceIn(0, 2))
                            .coerceAtLeast(0),
                        onSelect = { idx -> onPageTransitionModeChange(TRANSITION_MODES[idx]) },
                        leadingIcon = Icons.Outlined.Animation
                    )

                    NeuralSettingsDivider()

                    NeuralSettingsPickerRow(
                        title = "链接打开方式",
                        options = LINK_OPEN_LABELS,
                        selectedIndex = linkOpenMode.coerceIn(0, 1),
                        onSelect = onLinkOpenModeChange,
                        leadingIcon = Icons.Outlined.Layers
                    )

                    NeuralSettingsDivider()

                    NeuralSettingsSwitchRow(
                        title = "链接切换悬浮按钮",
                        subtitle = "在阅读页显示可拖动的快捷切换按钮",
                        leadingIcon = Icons.Outlined.TouchApp,
                        checked = linkModeFabEnabled,
                        onCheckedChange = onLinkModeFabEnabledChange
                    )

                    NeuralSettingsDivider()

                    NeuralSettingsSwitchRow(
                        title = "显示隐藏分类",
                        subtitle = if (isLoggedIn) {
                            "在词条底部显示用于维护的隐藏分类"
                        } else {
                            "登录后可同步此设置"
                        },
                        leadingIcon = Icons.Outlined.Visibility,
                        checked = showHiddenCategories,
                        onCheckedChange = onShowHiddenCategoriesChange,
                        enabled = isLoggedIn
                    )

                    NeuralSettingsDivider()

                    NeuralSettingsNavRow(
                        title = "默认打开链接",
                        subtitle = linkSubtitle,
                        leadingIcon = Icons.Outlined.Link,
                        isExternal = true,
                        onClick = { ThbWikiLinkRouter.openAppLinkSettings(context) }
                    )
                }
            }
        }
    }
}
