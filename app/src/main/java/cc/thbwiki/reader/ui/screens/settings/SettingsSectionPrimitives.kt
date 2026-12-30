package cc.thbwiki.reader.ui.screens.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.UnfoldMore
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cc.thbwiki.reader.ui.theme.rememberThbAdaptiveMetrics

/**
 * Neutral, monochrome-first design tokens inspired by Gemini's Neural Expressive settings UI.
 * Avoids heavy tonal surface tinting so grouped cards stay calm and readable in both light and dark themes.
 */
@Immutable
internal data class SettingsNeuralColors(
    val isDark: Boolean,
    val pageBackground: Color,
    val cardBackground: Color,
    val menuBackground: Color,
    val divider: Color,
    val titleText: Color,
    val subtitleText: Color,
    val sectionHeaderText: Color,
    val iconTint: Color,
    val chevronTint: Color,
    val accent: Color,
    val switchCheckedTrack: Color,
    val switchCheckedThumb: Color,
    val switchUncheckedTrack: Color,
    val switchUncheckedThumb: Color,
    val switchUncheckedBorder: Color,
    val destructive: Color
)

@Composable
internal fun rememberSettingsNeuralColors(): SettingsNeuralColors {
    val isDark = MaterialTheme.colorScheme.surface.luminance() < 0.5f
    return remember(isDark) {
        if (isDark) {
            SettingsNeuralColors(
                isDark = true,
                pageBackground = Color(0xFF111214),
                cardBackground = Color(0xFF1C1D20),
                menuBackground = Color(0xFF25262A),
                divider = Color(0xFF2C2E33),
                titleText = Color(0xFFF1F3F4),
                subtitleText = Color(0xFF9AA0A6),
                sectionHeaderText = Color(0xFF9AA0A6),
                iconTint = Color(0xFFE8EAED),
                chevronTint = Color(0xFF80868B),
                accent = Color(0xFF8AB4F8),
                switchCheckedTrack = Color(0xFF8AB4F8),
                switchCheckedThumb = Color(0xFF062E6F),
                switchUncheckedTrack = Color(0xFF25262A),
                switchUncheckedThumb = Color(0xFF9AA0A6),
                switchUncheckedBorder = Color(0xFF747775),
                destructive = Color(0xFFF28B82)
            )
        } else {
            SettingsNeuralColors(
                isDark = false,
                pageBackground = Color(0xFFF6F6F7),
                cardBackground = Color(0xFFFFFFFF),
                menuBackground = Color(0xFFFFFFFF),
                divider = Color(0xFFECECED),
                titleText = Color(0xFF141416),
                subtitleText = Color(0xFF6B6D72),
                sectionHeaderText = Color(0xFF6B6D72),
                iconTint = Color(0xFF1A1C1E),
                chevronTint = Color(0xFF76787D),
                accent = Color(0xFF1A73E8),
                switchCheckedTrack = Color(0xFF1A73E8),
                switchCheckedThumb = Color(0xFFFFFFFF),
                switchUncheckedTrack = Color(0xFFF3F4F6),
                switchUncheckedThumb = Color(0xFF5F6368),
                switchUncheckedBorder = Color(0xFF747775),
                destructive = Color(0xFFD93025)
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun NeuralSettingsPageScaffold(
    title: String,
    onBack: () -> Unit,
    snackbarHostState: SnackbarHostState? = null,
    modifier: Modifier = Modifier,
    content: LazyListScope.() -> Unit
) {
    val colors = rememberSettingsNeuralColors()
    val adaptive = rememberThbAdaptiveMetrics()

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = colors.pageBackground,
        snackbarHost = {
            if (snackbarHostState != null) {
                SnackbarHost(
                    hostState = snackbarHostState,
                    modifier = Modifier.navigationBarsPadding()
                )
            }
        },
        topBar = {
            CenterAlignedTopAppBar(
                title = {
                    Text(
                        text = title,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = colors.titleText,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = "返回",
                            tint = colors.titleText,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                },
                colors = TopAppBarDefaults.centerAlignedTopAppBarColors(
                    containerColor = colors.pageBackground,
                    scrolledContainerColor = colors.pageBackground
                )
            )
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(colors.pageBackground)
                .padding(innerPadding),
            contentAlignment = Alignment.TopCenter
        ) {
            LazyColumn(
                modifier = Modifier
                    .widthIn(max = adaptive.browseMaxWidth)
                    .fillMaxSize(),
                contentPadding = PaddingValues(
                    start = adaptive.browseHorizontalPadding,
                    end = adaptive.browseHorizontalPadding,
                    top = 8.dp,
                    bottom = 36.dp
                ),
                verticalArrangement = Arrangement.spacedBy(16.dp),
                content = content
            )
        }
    }
}

@Composable
internal fun NeuralSettingsSectionLabel(
    text: String,
    modifier: Modifier = Modifier
) {
    val colors = rememberSettingsNeuralColors()
    Text(
        text = text,
        fontSize = 13.5.sp,
        fontWeight = FontWeight.Medium,
        color = colors.sectionHeaderText,
        modifier = modifier.padding(start = 12.dp, top = 4.dp, bottom = 6.dp)
    )
}

@Composable
internal fun NeuralSettingsCard(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit
) {
    val colors = rememberSettingsNeuralColors()
    Surface(
        shape = RoundedCornerShape(24.dp),
        color = colors.cardBackground,
        modifier = modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            content = content
        )
    }
}

@Composable
internal fun NeuralSettingsDivider(
    modifier: Modifier = Modifier
) {
    val colors = rememberSettingsNeuralColors()
    HorizontalDivider(
        thickness = 0.6.dp,
        color = colors.divider,
        modifier = modifier.padding(horizontal = 18.dp)
    )
}

@Composable
internal fun NeuralSettingsNavRow(
    title: String,
    onClick: () -> Unit,
    leadingIcon: ImageVector? = null,
    subtitle: String? = null,
    trailingValue: String? = null,
    isExternal: Boolean = false,
    enabled: Boolean = true,
    modifier: Modifier = Modifier
) {
    val colors = rememberSettingsNeuralColors()
    Row(
        modifier = modifier
            .fillMaxWidth()
            .alpha(if (enabled) 1f else 0.48f)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .heightIn(min = 56.dp)
            .padding(horizontal = 18.dp, vertical = 15.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (leadingIcon != null) {
            Icon(
                imageVector = leadingIcon,
                contentDescription = null,
                tint = colors.iconTint,
                modifier = Modifier.size(22.dp)
            )
            Spacer(Modifier.width(16.dp))
        }

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            Text(
                text = title,
                fontSize = 16.sp,
                fontWeight = FontWeight.Normal,
                color = colors.titleText,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    fontSize = 13.5.sp,
                    lineHeight = 18.sp,
                    color = colors.subtitleText
                )
            }
        }

        if (!trailingValue.isNullOrBlank()) {
            Spacer(Modifier.width(10.dp))
            Text(
                text = trailingValue,
                fontSize = 14.5.sp,
                color = colors.subtitleText,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        Spacer(Modifier.width(6.dp))
        Icon(
            imageVector = if (isExternal) {
                Icons.AutoMirrored.Rounded.OpenInNew
            } else {
                Icons.AutoMirrored.Rounded.KeyboardArrowRight
            },
            contentDescription = null,
            tint = colors.chevronTint,
            modifier = Modifier.size(if (isExternal) 18.dp else 20.dp)
        )
    }
}

@Composable
internal fun NeuralSettingsPickerRow(
    title: String,
    options: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    leadingIcon: ImageVector? = null,
    subtitle: String? = null,
    selectedDisplayOverride: String? = null,
    enabled: Boolean = true,
    modifier: Modifier = Modifier
) {
    val colors = rememberSettingsNeuralColors()
    var expanded by remember { mutableStateOf(false) }
    val safeIndex = selectedIndex.coerceIn(0, (options.size - 1).coerceAtLeast(0))
    val currentLabel = selectedDisplayOverride ?: options.getOrElse(safeIndex) { "" }

    Box(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .alpha(if (enabled) 1f else 0.48f)
                .clickable(enabled = enabled, role = Role.Button) { expanded = true }
                .heightIn(min = 56.dp)
                .padding(horizontal = 18.dp, vertical = 15.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (leadingIcon != null) {
                Icon(
                    imageVector = leadingIcon,
                    contentDescription = null,
                    tint = colors.iconTint,
                    modifier = Modifier.size(22.dp)
                )
                Spacer(Modifier.width(16.dp))
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                Text(
                    text = title,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Normal,
                    color = colors.titleText,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (!subtitle.isNullOrBlank()) {
                    Text(
                        text = subtitle,
                        fontSize = 13.5.sp,
                        lineHeight = 18.sp,
                        color = colors.subtitleText
                    )
                }
            }

            Spacer(Modifier.width(10.dp))
            Text(
                text = currentLabel,
                fontSize = 14.5.sp,
                color = colors.subtitleText,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.width(4.dp))
            Icon(
                imageVector = Icons.Rounded.UnfoldMore,
                contentDescription = null,
                tint = colors.chevronTint,
                modifier = Modifier.size(18.dp)
            )
        }

        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
            shape = RoundedCornerShape(16.dp),
            containerColor = colors.menuBackground
        ) {
            options.forEachIndexed { idx, label ->
                val isSelected = idx == selectedIndex
                DropdownMenuItem(
                    text = {
                        Text(
                            text = label,
                            fontSize = 15.sp,
                            fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                            color = if (isSelected) colors.accent else colors.titleText
                        )
                    },
                    trailingIcon = if (isSelected) {
                        {
                            Icon(
                                imageVector = Icons.Rounded.Check,
                                contentDescription = null,
                                tint = colors.accent,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    } else null,
                    onClick = {
                        expanded = false
                        onSelect(idx)
                    }
                )
            }
        }
    }
}

@Composable
internal fun NeuralSettingsSwitchRow(
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    leadingIcon: ImageVector? = null,
    subtitle: String? = null,
    enabled: Boolean = true,
    modifier: Modifier = Modifier
) {
    val colors = rememberSettingsNeuralColors()
    Row(
        modifier = modifier
            .fillMaxWidth()
            .alpha(if (enabled) 1f else 0.48f)
            .clickable(enabled = enabled, role = Role.Switch) { onCheckedChange(!checked) }
            .heightIn(min = 56.dp)
            .padding(horizontal = 18.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (leadingIcon != null) {
            Icon(
                imageVector = leadingIcon,
                contentDescription = null,
                tint = colors.iconTint,
                modifier = Modifier.size(22.dp)
            )
            Spacer(Modifier.width(16.dp))
        }

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            Text(
                text = title,
                fontSize = 16.sp,
                fontWeight = FontWeight.Normal,
                color = colors.titleText
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    fontSize = 13.5.sp,
                    lineHeight = 18.sp,
                    color = colors.subtitleText
                )
            }
        }

        Spacer(Modifier.width(14.dp))
        Switch(
            checked = checked,
            onCheckedChange = if (enabled) onCheckedChange else null,
            enabled = enabled,
            colors = SwitchDefaults.colors(
                checkedThumbColor = colors.switchCheckedThumb,
                checkedTrackColor = colors.switchCheckedTrack,
                checkedBorderColor = Color.Transparent,
                uncheckedThumbColor = colors.switchUncheckedThumb,
                uncheckedTrackColor = colors.switchUncheckedTrack,
                uncheckedBorderColor = colors.switchUncheckedBorder
            )
        )
    }
}

@Composable
internal fun NeuralSettingsInfoRow(
    title: String,
    value: String,
    leadingIcon: ImageVector? = null,
    subtitle: String? = null,
    onClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val colors = rememberSettingsNeuralColors()
    Row(
        modifier = modifier
            .fillMaxWidth()
            .then(
                if (onClick != null) {
                    Modifier.clickable(role = Role.Button, onClick = onClick)
                } else {
                    Modifier
                }
            )
            .heightIn(min = 56.dp)
            .padding(horizontal = 18.dp, vertical = 15.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (leadingIcon != null) {
            Icon(
                imageVector = leadingIcon,
                contentDescription = null,
                tint = colors.iconTint,
                modifier = Modifier.size(22.dp)
            )
            Spacer(Modifier.width(16.dp))
        }

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            Text(
                text = title,
                fontSize = 16.sp,
                fontWeight = FontWeight.Normal,
                color = colors.titleText,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    fontSize = 13.5.sp,
                    lineHeight = 18.sp,
                    color = colors.subtitleText
                )
            }
        }

        Spacer(Modifier.width(12.dp))
        Text(
            text = value,
            fontSize = 14.5.sp,
            color = colors.subtitleText,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
internal fun NeuralSettingsActionRow(
    title: String,
    onClick: () -> Unit,
    leadingIcon: ImageVector? = null,
    subtitle: String? = null,
    isDestructive: Boolean = false,
    isLoading: Boolean = false,
    enabled: Boolean = true,
    modifier: Modifier = Modifier
) {
    val colors = rememberSettingsNeuralColors()
    val fg = if (isDestructive) colors.destructive else colors.titleText

    Row(
        modifier = modifier
            .fillMaxWidth()
            .alpha(if (enabled && !isLoading) 1f else 0.55f)
            .clickable(enabled = enabled && !isLoading, role = Role.Button, onClick = onClick)
            .heightIn(min = 56.dp)
            .padding(horizontal = 18.dp, vertical = 15.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (leadingIcon != null) {
            Icon(
                imageVector = leadingIcon,
                contentDescription = null,
                tint = if (isDestructive) colors.destructive else colors.iconTint,
                modifier = Modifier.size(22.dp)
            )
            Spacer(Modifier.width(16.dp))
        }

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            Text(
                text = title,
                fontSize = 16.sp,
                fontWeight = FontWeight.Normal,
                color = fg
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    fontSize = 13.5.sp,
                    lineHeight = 18.sp,
                    color = colors.subtitleText
                )
            }
        }

        if (isLoading) {
            Spacer(Modifier.width(12.dp))
            CircularProgressIndicator(
                strokeWidth = 2.dp,
                color = colors.accent,
                modifier = Modifier.size(18.dp)
            )
        }
    }
}

@Composable
internal fun NeuralSettingsLoginNotice(
    message: String,
    onRequestLogin: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = rememberSettingsNeuralColors()
    NeuralSettingsCard(modifier = modifier) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(role = Role.Button, onClick = onRequestLogin)
                .padding(horizontal = 18.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = message,
                fontSize = 13.5.sp,
                lineHeight = 18.sp,
                color = colors.subtitleText,
                modifier = Modifier.weight(1f)
            )
            Text(
                text = "登录",
                fontSize = 14.5.sp,
                fontWeight = FontWeight.Medium,
                color = colors.accent
            )
        }
    }
}

@Composable
internal fun SettingsSectionHeader(
    title: String,
    badge: String? = null,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
            color = MaterialTheme.colorScheme.primary
        )
        if (!badge.isNullOrBlank()) {
            Surface(
                shape = RoundedCornerShape(999.dp),
                color = MaterialTheme.colorScheme.secondaryContainer
            ) {
                Text(
                    text = badge,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                )
            }
        }
    }
}

@Composable
internal fun SettingsGroupedContainer(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(2.dp),
        content = content
    )
}
