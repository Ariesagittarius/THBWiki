package cc.thbwiki.reader.ui.components.templates

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.TravelExplore
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cc.thbwiki.reader.data.model.AlbumTrackField
import cc.thbwiki.reader.data.model.AlbumTrackItem
import cc.thbwiki.reader.data.music.MusicPlatformSearchHelper
import cc.thbwiki.reader.ui.components.LocalMusicSearchRequester
import cc.thbwiki.reader.ui.components.MusicSearchMicroIconButton
import cc.thbwiki.reader.data.model.WikiBlock
import cc.thbwiki.reader.data.model.WikiInlineSpan
import cc.thbwiki.reader.ui.components.WikiRichText
import cc.thbwiki.reader.ui.components.WikiSegmentedItemContainer
import cc.thbwiki.reader.ui.components.expressivePressMotion
import cc.thbwiki.reader.ui.theme.ThbCodeFontFamily

/**
 * Material 3 Expressive segmented native tracklist for THBWiki `table.musicTable`
 * (`模板:专辑曲目列表`, `模板:官方CD曲目列表`, `模板:视频节目列表`).
 */
@Composable
fun AlbumTracklistCard(
    tracklist: WikiBlock.AlbumTracklist,
    fontScale: Float,
    revealedHeimuIds: Set<String>,
    onToggleHeimu: (String) -> Unit,
    onWikiLinkClick: (String) -> Unit,
    onRedLinkClick: (String) -> Unit,
    onExternalLinkClick: (String) -> Unit,
    onFootnoteClick: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                imageVector = Icons.Rounded.Album,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(18.dp)
            )
            Text(
                text = tracklist.title.ifBlank { "曲目列表" },
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f)
            )
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.72f)
            ) {
                Text(
                    text = "${tracklist.tracks.size} 曲",
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp)
                )
            }
        }

        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)
        ) {
            tracklist.tracks.forEachIndexed { idx, track ->
                WikiSegmentedItemContainer(
                    index = idx,
                    count = tracklist.tracks.size,
                    containerColor = MaterialTheme.colorScheme.surfaceContainerLow
                ) {
                    AlbumTrackRow(
                        index = idx,
                        track = track,
                        albumTitle = tracklist.title,
                        fontScale = fontScale,
                        revealedHeimuIds = revealedHeimuIds,
                        onToggleHeimu = onToggleHeimu,
                        onWikiLinkClick = onWikiLinkClick,
                        onRedLinkClick = onRedLinkClick,
                        onExternalLinkClick = onExternalLinkClick,
                        onFootnoteClick = onFootnoteClick
                    )
                }
            }
        }
    }
}

@Composable
private fun AlbumTrackRow(
    index: Int,
    track: AlbumTrackItem,
    albumTitle: String,
    fontScale: Float,
    revealedHeimuIds: Set<String>,
    onToggleHeimu: (String) -> Unit,
    onWikiLinkClick: (String) -> Unit,
    onRedLinkClick: (String) -> Unit,
    onExternalLinkClick: (String) -> Unit,
    onFootnoteClick: (String) -> Unit
) {
    val onRequestMusicSearch = LocalMusicSearchRequester.current
    val musicSearchRequest = remember(track, albumTitle) {
        MusicPlatformSearchHelper.fromAlbumTrack(track = track, albumTitle = albumTitle)
    }
    val (badgeBg, badgeFg, kindTag) = when (track.trackKind) {
        "vocal" -> Triple(MaterialTheme.colorScheme.primaryContainer, MaterialTheme.colorScheme.onPrimaryContainer, "Vocal")
        "original_vocal" -> Triple(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.72f), MaterialTheme.colorScheme.onPrimaryContainer, "原创Vocal")
        "arrange" -> Triple(MaterialTheme.colorScheme.secondaryContainer, MaterialTheme.colorScheme.onSecondaryContainer, "Arrange")
        "original_arrange" -> Triple(MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.72f), MaterialTheme.colorScheme.onSecondaryContainer, "原创")
        "rearrange" -> Triple(MaterialTheme.colorScheme.tertiaryContainer, MaterialTheme.colorScheme.onTertiaryContainer, "再编曲")
        "cover" -> Triple(MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.8f), MaterialTheme.colorScheme.onTertiaryContainer, "翻唱")
        "voice" -> Triple(MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.65f), MaterialTheme.colorScheme.onTertiaryContainer, "配音")
        else -> Triple(MaterialTheme.colorScheme.surfaceContainerHigh, MaterialTheme.colorScheme.onSurfaceVariant, "")
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(7.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                modifier = Modifier
                    .widthIn(min = 32.dp)
                    .clip(MaterialTheme.shapes.extraSmall)
                    .background(badgeBg)
                    .padding(horizontal = 7.dp, vertical = 4.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = track.trackNumber.ifBlank { "%02d".format(index + 1) },
                    style = MaterialTheme.typography.labelMedium.copy(
                        fontWeight = FontWeight.ExtraBold,
                        fontFamily = ThbCodeFontFamily
                    ),
                    color = badgeFg
                )
            }

            val inlineTitleActions = remember(track.titleSpans, track.searchActions) {
                (track.searchActions + track.titleSpans.filterIsInstance<WikiInlineSpan.SearchAction>())
                    .distinctBy { it.url }
            }
            val cleanTitleSpans = remember(track.titleSpans) {
                track.titleSpans.filterNot { it is WikiInlineSpan.SearchAction }
            }

            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                if (cleanTitleSpans.isNotEmpty()) {
                    WikiRichText(
                        spans = cleanTitleSpans,
                        style = MaterialTheme.typography.titleSmall.copy(
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        ),
                        fontScale = fontScale,
                        revealedHeimuIds = revealedHeimuIds,
                        onToggleHeimu = onToggleHeimu,
                        onWikiLinkClick = onWikiLinkClick,
                        onRedLinkClick = onRedLinkClick,
                        onExternalLinkClick = onExternalLinkClick,
                        onFootnoteClick = onFootnoteClick
                    )
                } else {
                    Text(
                        text = track.titlePlain,
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
            }

            if (inlineTitleActions.isNotEmpty() || track.duration.isNotBlank() || (onRequestMusicSearch != null && musicSearchRequest != null)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (onRequestMusicSearch != null && musicSearchRequest != null) {
                        MusicSearchMicroIconButton(
                            onClick = { onRequestMusicSearch(musicSearchRequest) }
                        )
                    }
                    inlineTitleActions.forEach { action ->
                        SimilarTrackTonalIconButton(
                            action = action,
                            onClick = { onExternalLinkClick(action.url) }
                        )
                    }
                    if (track.duration.isNotBlank()) {
                        Surface(
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.8f)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(3.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Schedule,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(11.dp)
                                )
                                Text(
                                    text = track.duration,
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontFamily = ThbCodeFontFamily,
                                        fontSize = 11.sp
                                    ),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }
        }

        if (kindTag.isNotBlank() || track.fields.isNotEmpty()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 42.dp),
                verticalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                if (kindTag.isNotBlank()) {
                    Surface(
                        shape = CircleShape,
                        color = badgeBg.copy(alpha = 0.65f)
                    ) {
                        Text(
                            text = kindTag,
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp, fontWeight = FontWeight.SemiBold),
                            color = badgeFg,
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                        )
                    }
                }
                track.fields.forEach { field ->
                    AlbumTrackFieldRow(
                        field = field,
                        fontScale = fontScale,
                        revealedHeimuIds = revealedHeimuIds,
                        onToggleHeimu = onToggleHeimu,
                        onWikiLinkClick = onWikiLinkClick,
                        onRedLinkClick = onRedLinkClick,
                        onExternalLinkClick = onExternalLinkClick,
                        onFootnoteClick = onFootnoteClick
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AlbumTrackFieldRow(
    field: AlbumTrackField,
    fontScale: Float,
    revealedHeimuIds: Set<String>,
    onToggleHeimu: (String) -> Unit,
    onWikiLinkClick: (String) -> Unit,
    onRedLinkClick: (String) -> Unit,
    onExternalLinkClick: (String) -> Unit,
    onFootnoteClick: (String) -> Unit
) {
    val trailingActions = remember(field.searchActions, field.spans, field.ogTracks, field.sources) {
        (field.searchActions +
            field.spans.filterIsInstance<WikiInlineSpan.SearchAction>() +
            field.ogTracks.flatten().filterIsInstance<WikiInlineSpan.SearchAction>() +
            field.sources.flatten().filterIsInstance<WikiInlineSpan.SearchAction>())
            .distinctBy { it.url }
    }
    val cleanFieldSpans = remember(field.spans) {
        field.spans.filterNot { it is WikiInlineSpan.SearchAction }
    }
    val cleanOgTracks = remember(field.ogTracks) {
        field.ogTracks.mapNotNull { og ->
            og.filterNot { it is WikiInlineSpan.SearchAction }.takeIf { it.isNotEmpty() }
        }
    }
    val cleanSources = remember(field.sources) {
        field.sources.mapNotNull { src ->
            src.filterNot { it is WikiInlineSpan.SearchAction }.takeIf { it.isNotEmpty() }
        }
    }

    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(
            text = field.label,
            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier
                .widthIn(min = 42.dp)
                .padding(top = 2.dp)
        )
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            if (cleanFieldSpans.isNotEmpty()) {
                WikiRichText(
                    spans = cleanFieldSpans,
                    style = MaterialTheme.typography.bodySmall.copy(color = MaterialTheme.colorScheme.onSurface),
                    fontScale = fontScale * 0.94f,
                    revealedHeimuIds = revealedHeimuIds,
                    onToggleHeimu = onToggleHeimu,
                    onWikiLinkClick = onWikiLinkClick,
                    onRedLinkClick = onRedLinkClick,
                    onExternalLinkClick = onExternalLinkClick,
                    onFootnoteClick = onFootnoteClick
                )
            }
            if (cleanOgTracks.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    cleanOgTracks.forEach { ogSpans ->
                        Row(
                            verticalAlignment = Alignment.Top,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.MusicNote,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.78f),
                                modifier = Modifier
                                    .padding(top = 3.dp)
                                    .size(12.dp)
                            )
                            WikiRichText(
                                spans = ogSpans,
                                style = MaterialTheme.typography.bodySmall.copy(color = MaterialTheme.colorScheme.onSurface),
                                fontScale = fontScale * 0.92f,
                                revealedHeimuIds = revealedHeimuIds,
                                onToggleHeimu = onToggleHeimu,
                                onWikiLinkClick = onWikiLinkClick,
                                onRedLinkClick = onRedLinkClick,
                                onExternalLinkClick = onExternalLinkClick,
                                onFootnoteClick = onFootnoteClick,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
            }
            if (cleanSources.isNotEmpty()) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    cleanSources.forEach { srcSpans ->
                        Surface(
                            shape = MaterialTheme.shapes.extraSmall,
                            color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.75f)
                        ) {
                            Box(modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)) {
                                WikiRichText(
                                    spans = srcSpans,
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    ),
                                    fontScale = fontScale * 0.9f,
                                    revealedHeimuIds = revealedHeimuIds,
                                    onToggleHeimu = onToggleHeimu,
                                    onWikiLinkClick = onWikiLinkClick,
                                    onRedLinkClick = onRedLinkClick,
                                    onExternalLinkClick = onExternalLinkClick,
                                    onFootnoteClick = onFootnoteClick
                                )
                            }
                        }
                    }
                }
            }
        }
        if (trailingActions.isNotEmpty()) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(3.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                trailingActions.forEach { action ->
                    TrackFieldSearchMicroButton(
                        action = action,
                        onClick = { onExternalLinkClick(action.url) }
                    )
                }
            }
        }
    }
}

@Composable
private fun SimilarTrackTonalIconButton(
    action: WikiInlineSpan.SearchAction,
    onClick: () -> Unit
) {
    val label = action.label.ifBlank { "搜索相似同人曲" }
    val interaction = remember(action.url) { MutableInteractionSource() }
    Box(
        modifier = Modifier
            .size(26.dp)
            .expressivePressMotion(interaction, pressedScale = 0.92f)
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.76f))
            .semantics {
                role = Role.Button
                contentDescription = label
            }
            .clickable(
                interactionSource = interaction,
                indication = ripple(bounded = true, radius = 13.dp),
                onClick = onClick
            ),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = Icons.Rounded.TravelExplore,
            contentDescription = label,
            tint = MaterialTheme.colorScheme.onSecondaryContainer,
            modifier = Modifier.size(14.dp)
        )
    }
}

@Composable
private fun TrackFieldSearchMicroButton(
    action: WikiInlineSpan.SearchAction,
    onClick: () -> Unit
) {
    val label = action.label.ifBlank { "流通检索" }
    val interaction = remember(action.url) { MutableInteractionSource() }
    Box(
        modifier = Modifier
            .size(22.dp)
            .expressivePressMotion(interaction, pressedScale = 0.92f)
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.65f))
            .semantics {
                role = Role.Button
                contentDescription = label
            }
            .clickable(
                interactionSource = interaction,
                indication = ripple(bounded = true, radius = 11.dp),
                onClick = onClick
            ),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = Icons.Rounded.Search,
            contentDescription = label,
            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f),
            modifier = Modifier.size(13.dp)
        )
    }
}
