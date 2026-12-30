package cc.thbwiki.reader.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SplitButtonDefaults
import androidx.compose.material3.SplitButtonLayout
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cc.thbwiki.reader.data.model.MusicRoomTrack
import cc.thbwiki.reader.data.music.MusicPlatformSearchHelper
import cc.thbwiki.reader.data.model.WikiBlock
import cc.thbwiki.reader.ui.theme.LocalThbReduceMotion
import cc.thbwiki.reader.ui.theme.ThbCodeFontFamily

/**
 * Museum-grade Google Arts & Culture + Material 3 Expressive renderer for THBWiki Music Room
 * soundtrack & ZUN liner-notes sections.
 */
@Composable
fun MusicRoomSectionBlock(
    section: WikiBlock.MusicRoomSection,
    fontScale: Float,
    revealedHeimuIds: Set<String>,
    onToggleHeimu: (String) -> Unit,
    onWikiLinkClick: (String) -> Unit,
    onRedLinkClick: (String) -> Unit,
    onExternalLinkClick: (String) -> Unit,
    onFootnoteClick: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    if (section.tracks.isEmpty()) return

    var showJapanese by rememberSaveable { mutableStateOf(true) }
    val playback by InlineAudioController.state.collectAsState()

    val hasAnyJaComment = remember(section.tracks) {
        section.tracks.any { it.commentJa.isNotBlank() }
    }
    val playlist = remember(section.tracks) {
        section.tracks.mapNotNull { t ->
            val url = t.audioUrl ?: return@mapNotNull null
            AudioTrackMeta(
                url = url,
                title = t.titleZh.ifBlank { t.titleJa }.ifBlank { t.audioFileName },
                artist = t.composer.ifBlank { "ZUN" },
                album = "THBWiki Music Room"
            )
        }
    }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Expressive header strip: track count + playlist auto-advance strategy + bilingual toggle
        var strategyMenuExpanded by remember { mutableStateOf(false) }
        val isThisPlaylistPlaying = remember(playlist, playback.activeUrl, playback.isPlaying) {
            playback.isPlaying && playlist.any { it.url == playback.activeUrl }
        }

        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.72f)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Album,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.size(15.dp)
                        )
                        Text(
                            text = "${section.tracks.size} 首原声曲目",
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = MaterialTheme.colorScheme.onSecondaryContainer
                        )
                    }
                }

                if (hasAnyJaComment) {
                    WikiConnectedModeGroup(
                        options = listOf("中日对照", "仅中译"),
                        selectedIndex = if (showJapanese) 0 else 1,
                        onSelect = { showJapanese = (it == 0) },
                        compact = true
                    )
                }
            }

            if (playlist.size > 1) {
                val reduceMotion = LocalThbReduceMotion.current
                val menuArrowRotation by animateFloatAsState(
                    targetValue = if (strategyMenuExpanded) 180f else 0f,
                    animationSpec = if (reduceMotion) snap() else MaterialTheme.motionScheme.fastSpatialSpec(),
                    label = "musicRoomSplitArrow"
                )
                val splitColors = if (isThisPlaylistPlaying) {
                    ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary
                    )
                } else {
                    ButtonDefaults.filledTonalButtonColors(
                        containerColor = MaterialTheme.colorScheme.primaryContainer,
                        contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                }

                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    itemVerticalAlignment = Alignment.CenterVertically
                ) {
                    Box {
                        SplitButtonLayout(
                            leadingButton = {
                                SplitButtonDefaults.TonalLeadingButton(
                                    onClick = {
                                        if (isThisPlaylistPlaying) {
                                            InlineAudioController.toggleCurrentPlayPause()
                                        } else {
                                            InlineAudioController.playAllFromStart(playlist)
                                        }
                                    },
                                    colors = splitColors
                                ) {
                                    Icon(
                                        imageVector = if (isThisPlaylistPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                        contentDescription = null,
                                        modifier = Modifier.size(SplitButtonDefaults.LeadingIconSize)
                                    )
                                    Spacer(Modifier.width(6.dp))
                                    Text(
                                        text = if (isThisPlaylistPlaying) "暂停连播" else "连播全辑",
                                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold)
                                    )
                                }
                            },
                            trailingButton = {
                                SplitButtonDefaults.TonalTrailingButton(
                                    checked = strategyMenuExpanded,
                                    onCheckedChange = { strategyMenuExpanded = it },
                                    colors = splitColors
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.KeyboardArrowDown,
                                        contentDescription = "选择播放模式",
                                        modifier = Modifier
                                            .size(SplitButtonDefaults.TrailingIconSize)
                                            .rotate(menuArrowRotation)
                                    )
                                }
                            }
                        )

                        DropdownMenu(
                            expanded = strategyMenuExpanded,
                            onDismissRequest = { strategyMenuExpanded = false }
                        ) {
                            AudioPlaybackMode.entries.forEach { mode ->
                                val selected = playback.playbackMode == mode
                                DropdownMenuItem(
                                    text = {
                                        Text(
                                            text = mode.label,
                                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                                            color = if (selected) {
                                                MaterialTheme.colorScheme.primary
                                            } else {
                                                MaterialTheme.colorScheme.onSurface
                                            }
                                        )
                                    },
                                    leadingIcon = {
                                        Icon(
                                            imageVector = playbackModeIcon(mode),
                                            contentDescription = null,
                                            tint = if (selected) {
                                                MaterialTheme.colorScheme.primary
                                            } else {
                                                MaterialTheme.colorScheme.onSurfaceVariant
                                            },
                                            modifier = Modifier.size(18.dp)
                                        )
                                    },
                                    onClick = {
                                        InlineAudioController.setPlaybackMode(mode)
                                        strategyMenuExpanded = false
                                    }
                                )
                            }
                        }
                    }

                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.surfaceContainerLow
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Icon(
                                imageVector = playbackModeIcon(playback.playbackMode),
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(14.dp)
                            )
                            Text(
                                text = playback.playbackMode.label,
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium),
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }

        section.tracks.forEach { track ->
            MusicRoomTrackCard(
                track = track,
                playlist = playlist,
                playback = playback,
                showJapanese = showJapanese,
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

@Composable
private fun MusicRoomTrackCard(
    track: MusicRoomTrack,
    playlist: List<AudioTrackMeta>,
    playback: AudioPlaybackState,
    showJapanese: Boolean,
    fontScale: Float,
    revealedHeimuIds: Set<String>,
    onToggleHeimu: (String) -> Unit,
    onWikiLinkClick: (String) -> Unit,
    onRedLinkClick: (String) -> Unit,
    onExternalLinkClick: (String) -> Unit,
    onFootnoteClick: (String) -> Unit
) {
    val isActive = track.audioUrl != null && playback.activeUrl == track.audioUrl
    val isPlaying = isActive && playback.isPlaying
    val isBuffering = isActive && playback.isBuffering
    val positionMs = if (isActive) playback.positionMs else 0
    val durationMs = if (isActive) playback.durationMs else 0
    val errorText = if (isActive) playback.error else null

    val reduceMotion = LocalThbReduceMotion.current
    val onRequestMusicSearch = LocalMusicSearchRequester.current
    val musicSearchRequest = remember(track) { MusicPlatformSearchHelper.fromMusicRoomTrack(track) }
    val cardContainerColor by animateColorAsState(
        targetValue = if (isActive) {
            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.22f)
        } else {
            MaterialTheme.colorScheme.surfaceContainerLowest
        },
        animationSpec = if (reduceMotion) snap() else MaterialTheme.motionScheme.fastEffectsSpec(),
        label = "musicRoomCardBg"
    )
    val cardBorderColor by animateColorAsState(
        targetValue = if (isActive) {
            MaterialTheme.colorScheme.primary.copy(alpha = 0.42f)
        } else {
            MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)
        },
        animationSpec = if (reduceMotion) snap() else MaterialTheme.motionScheme.fastEffectsSpec(),
        label = "musicRoomCardBorder"
    )

    val cookieShape = MaterialShapes.Cookie4Sided.toShape()

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        color = cardContainerColor,
        border = BorderStroke(if (isActive) 1.1.dp else 0.7.dp, cardBorderColor)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // 1. Meta row: Track No. + Category (with clickable character links) + Composer badge
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Surface(
                    shape = if (isPlaying) cookieShape else MaterialTheme.shapes.extraSmall,
                    color = if (isActive) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.primaryContainer
                    }
                ) {
                    Row(
                        modifier = Modifier.padding(
                            horizontal = if (isPlaying) 10.dp else 8.dp,
                            vertical = if (isPlaying) 5.dp else 3.dp
                        ),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        if (isPlaying) {
                            Icon(
                                imageVector = Icons.Rounded.GraphicEq,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onPrimary,
                                modifier = Modifier.size(12.dp)
                            )
                        }
                        Text(
                            text = "%02d".format(track.trackNumber),
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontFamily = ThbCodeFontFamily,
                                fontWeight = FontWeight.Bold
                            ),
                            color = if (isActive) {
                                MaterialTheme.colorScheme.onPrimary
                            } else {
                                MaterialTheme.colorScheme.onPrimaryContainer
                            }
                        )
                    }
                }

                Box(modifier = Modifier.weight(1f)) {
                    if (track.categorySpans.isNotEmpty()) {
                        WikiRichText(
                            spans = track.categorySpans,
                            style = MaterialTheme.typography.labelMedium.copy(
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                fontWeight = FontWeight.Medium,
                                lineHeight = 18.sp
                            ),
                            revealedHeimuIds = revealedHeimuIds,
                            onToggleHeimu = onToggleHeimu,
                            onWikiLinkClick = onWikiLinkClick,
                            onRedLinkClick = onRedLinkClick,
                            onExternalLinkClick = onExternalLinkClick,
                            onFootnoteClick = onFootnoteClick
                        )
                    } else if (track.categoryText.isNotBlank()) {
                        Text(
                            text = track.categoryText,
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Medium),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                if (track.composer.isNotBlank()) {
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.surfaceContainerHigh
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.MusicNote,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(12.dp)
                            )
                            Text(
                                text = track.composer,
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1
                            )
                        }
                    }
                }

                if (onRequestMusicSearch != null && musicSearchRequest != null) {
                    MusicSearchMicroIconButton(
                        onClick = { onRequestMusicSearch(musicSearchRequest) }
                    )
                }
            }

            // 2. Track Titles (Chinese clickable + Japanese original subtitle)
            val primaryTitle = track.titleZh.ifBlank { track.titleJa }
            val secondaryJa = if (track.titleZh.isNotBlank() && track.titleJa.isNotBlank() && track.titleJa != track.titleZh) {
                track.titleJa
            } else {
                ""
            }
            val titleTarget = track.titleZhPage

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .then(
                        if (!titleTarget.isNullOrBlank()) {
                            Modifier
                                .clip(RoundedCornerShape(12.dp))
                                .clickable {
                                    if (track.titleZhIsRed) onRedLinkClick(titleTarget)
                                    else onWikiLinkClick(titleTarget)
                                }
                                .padding(vertical = 2.dp)
                        } else {
                            Modifier
                        }
                    ),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = primaryTitle.ifBlank { "曲目 ${track.trackNumber}" },
                        style = MaterialTheme.typography.titleMedium.copy(
                            fontWeight = FontWeight.Bold,
                            fontSize = (17 * fontScale).sp,
                            lineHeight = (23 * fontScale).sp
                        ),
                        color = if (!titleTarget.isNullOrBlank()) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurface
                        },
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    if (!titleTarget.isNullOrBlank()) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                            contentDescription = "查看曲目词条",
                            tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.72f),
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    track.titleFootnotes.forEach { ref ->
                        Surface(
                            onClick = { onFootnoteClick(ref.footnoteId) },
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.secondaryContainer
                        ) {
                            Text(
                                text = "[${ref.label}]",
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 11.sp
                                ),
                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp)
                            )
                        }
                    }
                }
                if (secondaryJa.isNotBlank()) {
                    Text(
                        text = secondaryJa,
                        style = MaterialTheme.typography.bodySmall.copy(
                            fontSize = (13 * fontScale).sp,
                            lineHeight = (18 * fontScale).sp
                        ),
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            // 3. Integrated Audio Player Strip (connected to system MediaSession + MusicRoom playlist)
            val audioUrl = track.audioUrl
            if (!audioUrl.isNullOrBlank()) {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = MaterialTheme.shapes.medium,
                    color = MaterialTheme.colorScheme.surfaceContainerLow
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 9.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            ExpressivePlayPauseButton(
                                isPlaying = isPlaying,
                                isBuffering = isBuffering,
                                onClick = {
                                    InlineAudioController.togglePlay(
                                        url = audioUrl,
                                        title = primaryTitle.ifBlank { track.audioFileName },
                                        artist = track.composer.ifBlank { "ZUN" },
                                        album = "THBWiki Music Room",
                                        queue = playlist
                                    )
                                },
                                buttonSize = 40.dp,
                                iconSize = 22.dp
                            )

                            Spacer(Modifier.width(10.dp))

                            Column(modifier = Modifier.weight(1f)) {
                                val statusLine = when {
                                    errorText != null -> errorText
                                    isBuffering -> "缓冲中…"
                                    isActive && durationMs > 0 -> "${formatAudioTime(positionMs)} / ${formatAudioTime(durationMs)}"
                                    track.audioFileName.isNotBlank() -> "试听原曲 · ${track.audioFileName}"
                                    else -> "点击试听原曲"
                                }
                                Text(
                                    text = statusLine,
                                    style = MaterialTheme.typography.labelMedium.copy(
                                        fontFamily = if (isActive && durationMs > 0) ThbCodeFontFamily else MaterialTheme.typography.labelMedium.fontFamily,
                                        fontWeight = if (isActive) FontWeight.SemiBold else FontWeight.Normal
                                    ),
                                    color = when {
                                        errorText != null -> MaterialTheme.colorScheme.error
                                        isActive -> MaterialTheme.colorScheme.primary
                                        else -> MaterialTheme.colorScheme.onSurfaceVariant
                                    },
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }

                            IconButton(
                                onClick = { InlineAudioController.cyclePlaybackMode() },
                                modifier = Modifier.size(34.dp)
                            ) {
                                Icon(
                                    imageVector = playbackModeIcon(playback.playbackMode),
                                    contentDescription = playback.playbackMode.label,
                                    tint = if (playback.playbackMode == AudioPlaybackMode.SINGLE_STOP) {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    } else {
                                        MaterialTheme.colorScheme.primary
                                    },
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }

                        AnimatedVisibility(
                            visible = isActive && durationMs > 0,
                            enter = wikiExpandTransition(),
                            exit = wikiCollapseTransition()
                        ) {
                            ExpressiveWavyAudioProgressBar(
                                positionMs = positionMs,
                                durationMs = durationMs,
                                isPlaying = isPlaying,
                                onSeek = { InlineAudioController.seekTo(audioUrl, it) },
                                modifier = Modifier.padding(top = 6.dp)
                            )
                        }
                    }
                }
            }

            // 3.5 Optional Source / File Tag (e.g., ST1.MDT, ST2.MDT, ZIPANGU.MDT[2])
            if (track.sourceLabel.isNotBlank() || track.sourceFootnotes.isNotEmpty()) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.78f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 10.dp, vertical = 5.dp),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (track.sourceLabel.isNotBlank()) {
                            Text(
                                text = track.sourceLabel,
                                style = MaterialTheme.typography.labelMedium.copy(
                                    fontFamily = ThbCodeFontFamily,
                                    fontWeight = FontWeight.SemiBold
                                ),
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        track.sourceFootnotes.forEach { ref ->
                            Spacer(Modifier.width(5.dp))
                            Surface(
                                onClick = { onFootnoteClick(ref.footnoteId) },
                                shape = CircleShape,
                                color = MaterialTheme.colorScheme.secondaryContainer
                            ) {
                                Text(
                                    text = "[${ref.label}]",
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 10.5.sp
                                    ),
                                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                                    modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                                )
                            }
                        }
                    }
                }
            }

            // 4. ZUN Liner Notes (Bilingual Editorial Block)
            val hasJaRaw = track.commentJa.isNotBlank()
            val hasJa = showJapanese && hasJaRaw
            val hasZh = track.commentZh.isNotBlank()
            if (hasJa || hasZh) {
                val railColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.48f)
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .animateContentSize(
                            animationSpec = if (reduceMotion) snap() else MaterialTheme.motionScheme.defaultSpatialSpec()
                        ),
                    shape = MaterialTheme.shapes.small,
                    color = MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.65f)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .drawBehind {
                                val barX = 12.dp.toPx()
                                val vPad = 10.dp.toPx()
                                val barW = 3.dp.toPx()
                                val barH = (size.height - vPad * 2f).coerceAtLeast(0f)
                                if (barH > 0f) {
                                    val radius = barW / 2f
                                    drawRoundRect(
                                        color = railColor,
                                        topLeft = Offset(barX, vPad),
                                        size = Size(barW, barH),
                                        cornerRadius = CornerRadius(radius, radius)
                                    )
                                }
                            }
                            .padding(start = 25.dp, end = 12.dp, top = 10.dp, bottom = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                            if (hasJaRaw) {
                                AnimatedVisibility(
                                    visible = showJapanese,
                                    enter = wikiExpandTransition(),
                                    exit = wikiCollapseTransition()
                                ) {
                                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Text(
                                            text = track.commentJa,
                                            style = MaterialTheme.typography.bodySmall.copy(
                                                fontSize = (13 * fontScale).sp,
                                                lineHeight = (20 * fontScale).sp
                                            ),
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        if (hasZh) {
                                            HorizontalDivider(
                                                thickness = 0.5.dp,
                                                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
                                            )
                                        }
                                    }
                                }
                            }
                            if (hasZh) {
                                Text(
                                    text = track.commentZh,
                                    style = MaterialTheme.typography.bodyMedium.copy(
                                        fontSize = (14.5f * fontScale).sp,
                                        lineHeight = (23 * fontScale).sp
                                    ),
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                    }
                }
            }
        }
    }
}
