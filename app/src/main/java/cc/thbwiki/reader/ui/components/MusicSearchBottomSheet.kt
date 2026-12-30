package cc.thbwiki.reader.ui.components

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.PlayCircle
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.SheetValue
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import cc.thbwiki.reader.data.music.MusicPlatform
import cc.thbwiki.reader.data.music.MusicPlatformGroup
import cc.thbwiki.reader.data.music.MusicPlatformSearchHelper
import cc.thbwiki.reader.data.music.MusicSearchKind
import cc.thbwiki.reader.data.music.MusicSearchRequest
import cc.thbwiki.reader.ui.navigation.ExternalBrowserLauncher

/**
 * Article-scoped trigger for opening the cross-platform music search bottom sheet from
 * tracklists, lyrics track info cards, music room tracks, and music/album infoboxes.
 */
val LocalMusicSearchRequester = compositionLocalOf<((MusicSearchRequest) -> Unit)?> { null }

private object MusicSearchPrefs {
    private const val PREFS_NAME = "thbwiki_music_search_prefs"
    private const val KEY_LAST_PLATFORM_ID = "last_platform_id"

    fun getLastPlatform(context: Context): MusicPlatform? {
        val id = runCatching {
            context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .getString(KEY_LAST_PLATFORM_ID, null)
        }.getOrNull()
        return MusicPlatform.fromId(id)
    }

    fun saveLastPlatform(context: Context, platform: MusicPlatform) {
        runCatching {
            context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putString(KEY_LAST_PLATFORM_ID, platform.id)
                .apply()
        }
    }
}

/**
 * Compact 26dp tonal icon trigger aligned with MD3E track row action buttons.
 */
@Composable
fun MusicSearchMicroIconButton(
    onClick: () -> Unit,
    contentDesc: String = "搜歌",
    modifier: Modifier = Modifier
) {
    val interaction = remember { MutableInteractionSource() }
    Box(
        modifier = modifier
            .size(26.dp)
            .expressivePressMotion(interaction, pressedScale = 0.92f)
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.85f))
            .semantics {
                role = Role.Button
                contentDescription = contentDesc
            }
            .clickable(
                interactionSource = interaction,
                indication = ripple(bounded = true),
                onClick = onClick
            ),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = Icons.Rounded.Headphones,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSecondaryContainer,
            modifier = Modifier.size(14.dp)
        )
    }
}

/**
 * Compact MD3E tonal pill trigger for infoboxes and track hero headers.
 */
@Composable
fun MusicSearchTonalPillButton(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val interaction = remember { MutableInteractionSource() }
    Surface(
        shape = CircleShape,
        color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.88f),
        modifier = modifier
            .expressivePressMotion(interaction, pressedScale = 0.95f)
            .clip(CircleShape)
            .clickable(
                interactionSource = interaction,
                indication = ripple(bounded = true),
                onClick = onClick
            )
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Icon(
                imageVector = Icons.Rounded.Headphones,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSecondaryContainer,
                modifier = Modifier.size(13.dp)
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.onSecondaryContainer,
                maxLines = 1
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun MusicSearchBottomSheet(
    request: MusicSearchRequest,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val sheetState = rememberBottomSheetState(
        initialValue = SheetValue.Hidden,
        enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded)
    )
    var query by rememberSaveable(request) { mutableStateOf(request.defaultQuery) }
    val lastPlatform = remember(context) { MusicSearchPrefs.getLastPlatform(context) }

    fun launchPlatform(platform: MusicPlatform) {
        val target = MusicPlatformSearchHelper.buildLaunchTarget(
            platform = platform,
            rawQuery = query,
            kind = request.kind
        ) ?: return
        MusicSearchPrefs.saveLastPlatform(context, platform)
        onDismiss()
        ExternalBrowserLauncher.openAppUriOrWebFallback(
            context = context,
            appUri = target.appUri,
            webUrl = target.webUrl
        )
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // 1. Concise Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.primaryContainer,
                    modifier = Modifier.size(40.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Rounded.Headphones,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(
                        text = if (request.kind == MusicSearchKind.ALBUM) "搜专辑" else "搜歌",
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    val summaryLine = buildString {
                        append(request.displayTitle)
                        if (request.subtitle.isNotBlank()) {
                            append(" · ")
                            append(request.subtitle)
                        }
                    }
                    if (summaryLine.isNotBlank()) {
                        Text(
                            text = summaryLine,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            // 2. Editable Query Field
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                singleLine = true,
                placeholder = {
                    Text(
                        text = "检索词",
                        style = MaterialTheme.typography.bodyMedium
                    )
                },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Rounded.Search,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                },
                trailingIcon = {
                    if (query.isNotEmpty()) {
                        IconButton(onClick = { query = "" }) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = "清空",
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(
                    onSearch = {
                        launchPlatform(lastPlatform ?: MusicPlatform.NETEASE_CLOUD_MUSIC)
                    }
                ),
                shape = MaterialTheme.shapes.large,
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
                    unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
                    focusedBorderColor = MaterialTheme.colorScheme.primary,
                    unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant
                ),
                modifier = Modifier.fillMaxWidth()
            )

            // 3. Preset Chips (only when multiple distinct queries are available)
            if (request.presets.size > 1) {
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    request.presets.forEach { preset ->
                        val selected = query.trim().equals(preset.query, ignoreCase = true)
                        FilterChip(
                            selected = selected,
                            onClick = { query = preset.query },
                            label = {
                                Text(
                                    text = preset.label,
                                    style = MaterialTheme.typography.labelMedium
                                )
                            },
                            shape = CircleShape,
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = MaterialTheme.colorScheme.secondaryContainer,
                                selectedLabelColor = MaterialTheme.colorScheme.onSecondaryContainer
                            )
                        )
                    }
                }
            }

            // 4. Grouped MD3E Segmented Platform Lists (Domestic first, Global second)
            val canSearch = query.trim().isNotEmpty()
            MusicPlatformGroupSection(
                group = MusicPlatformGroup.DOMESTIC,
                platforms = MusicPlatform.domesticPlatforms,
                lastPlatform = lastPlatform,
                enabled = canSearch,
                onSelect = ::launchPlatform
            )

            MusicPlatformGroupSection(
                group = MusicPlatformGroup.GLOBAL,
                platforms = MusicPlatform.globalPlatforms,
                lastPlatform = lastPlatform,
                enabled = canSearch,
                onSelect = ::launchPlatform
            )

            Spacer(Modifier.height(2.dp))
        }
    }
}

@Composable
private fun MusicPlatformGroupSection(
    group: MusicPlatformGroup,
    platforms: List<MusicPlatform>,
    lastPlatform: MusicPlatform?,
    enabled: Boolean,
    onSelect: (MusicPlatform) -> Unit
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Text(
            text = group.label,
            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 4.dp)
        )
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)
        ) {
            platforms.forEachIndexed { idx, platform ->
                WikiSegmentedItemContainer(
                    index = idx,
                    count = platforms.size,
                    containerColor = MaterialTheme.colorScheme.surfaceContainerLowest
                ) {
                    MusicPlatformRow(
                        platform = platform,
                        isLastUsed = platform == lastPlatform,
                        enabled = enabled,
                        onClick = { onSelect(platform) }
                    )
                }
            }
        }
    }
}

@Composable
private fun MusicPlatformRow(
    platform: MusicPlatform,
    isLastUsed: Boolean,
    enabled: Boolean,
    onClick: () -> Unit
) {
    val interaction = remember(platform) { MutableInteractionSource() }
    val (icon, badgeBg, badgeFg) = platformVisualTokens(platform)

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .expressivePressMotion(interaction, pressedScale = 0.985f)
            .clickable(
                enabled = enabled,
                interactionSource = interaction,
                indication = ripple(),
                onClick = onClick
            )
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Surface(
            shape = CircleShape,
            color = if (enabled) badgeBg else badgeBg.copy(alpha = 0.45f),
            modifier = Modifier.size(34.dp)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = if (enabled) badgeFg else badgeFg.copy(alpha = 0.45f),
                    modifier = Modifier.size(18.dp)
                )
            }
        }

        Text(
            text = platform.displayName,
            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
            color = if (enabled) {
                MaterialTheme.colorScheme.onSurface
            } else {
                MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f)
            },
            modifier = Modifier.weight(1f)
        )

        if (isLastUsed) {
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.primaryContainer
            ) {
                Text(
                    text = "上次",
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                )
            }
        }

        Icon(
            imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = if (enabled) 0.72f else 0.3f),
            modifier = Modifier.size(16.dp)
        )
    }
}

@Composable
private fun platformVisualTokens(platform: MusicPlatform): Triple<ImageVector, Color, Color> =
    when (platform) {
        MusicPlatform.NETEASE_CLOUD_MUSIC -> Triple(
            Icons.Rounded.MusicNote,
            MaterialTheme.colorScheme.errorContainer,
            MaterialTheme.colorScheme.onErrorContainer
        )
        MusicPlatform.BILIBILI -> Triple(
            Icons.Rounded.PlayCircle,
            MaterialTheme.colorScheme.tertiaryContainer,
            MaterialTheme.colorScheme.onTertiaryContainer
        )
        MusicPlatform.YOUTUBE_MUSIC -> Triple(
            Icons.Rounded.Headphones,
            MaterialTheme.colorScheme.primaryContainer,
            MaterialTheme.colorScheme.onPrimaryContainer
        )
        MusicPlatform.SPOTIFY -> Triple(
            Icons.Rounded.GraphicEq,
            MaterialTheme.colorScheme.secondaryContainer,
            MaterialTheme.colorScheme.onSecondaryContainer
        )
        MusicPlatform.APPLE_MUSIC -> Triple(
            Icons.Rounded.LibraryMusic,
            MaterialTheme.colorScheme.surfaceContainerHigh,
            MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
