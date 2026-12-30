package cc.thbwiki.reader.ui.components.templates

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.CalendarToday
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cc.thbwiki.reader.data.model.GalleryImage
import cc.thbwiki.reader.data.model.LyricsTrackEntry
import cc.thbwiki.reader.data.model.LyricsTrackField
import cc.thbwiki.reader.data.music.MusicPlatformSearchHelper
import cc.thbwiki.reader.ui.components.LocalMusicSearchRequester
import cc.thbwiki.reader.ui.components.MusicSearchMicroIconButton
import cc.thbwiki.reader.ui.components.MusicSearchTonalPillButton
import cc.thbwiki.reader.data.model.WikiBlock
import cc.thbwiki.reader.ui.components.WikiRichText
import cc.thbwiki.reader.ui.components.WikiSegmentedItemContainer
import cc.thbwiki.reader.ui.components.expressivePressMotion
import cc.thbwiki.reader.ui.components.safeNonNegativeDp
import cc.thbwiki.reader.ui.theme.LocalThbReduceMotion
import coil.compose.AsyncImage
import cc.thbwiki.reader.ui.theme.ThbCodeFontFamily

private const val INITIAL_VISIBLE_VARIANTS = 6

/**
 * Material 3 Expressive native track-info card for THBWiki `歌词:` namespace `曲目信息` tables.
 *
 * Strictly avoids `IntrinsicSize` and `BoxWithConstraints`, and guards all spring-animated
 * dimensions with [safeNonNegativeDp] to prevent underdamped spatial overshoot crashes.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun LyricsTrackInfoCard(
    info: WikiBlock.LyricsTrackInfo,
    fontScale: Float,
    revealedHeimuIds: Set<String>,
    onToggleHeimu: (String) -> Unit,
    onWikiLinkClick: (String) -> Unit,
    onRedLinkClick: (String) -> Unit,
    onExternalLinkClick: (String) -> Unit,
    onFootnoteClick: (String) -> Unit,
    onImageClick: (GalleryImage) -> Unit,
    modifier: Modifier = Modifier
) {
    val reduceMotion = LocalThbReduceMotion.current
    var cardExpanded by rememberSaveable(info.headerTitle, info.initiallyCollapsed) {
        mutableStateOf(!info.initiallyCollapsed)
    }
    var variantsExpanded by rememberSaveable(info.headerTitle, info.otherVersions.size) {
        mutableStateOf(false)
    }
    var showAllVariants by rememberSaveable(info.headerTitle, info.otherVersions.size) {
        mutableStateOf(false)
    }

    val headerChevronRotation by animateFloatAsState(
        targetValue = if (cardExpanded) 180f else 0f,
        animationSpec = if (reduceMotion) snap() else MaterialTheme.motionScheme.fastSpatialSpec(),
        label = "lyricsTrackHeaderChevron"
    )
    val cardCornerRaw by animateDpAsState(
        targetValue = if (cardExpanded) 24.dp else 20.dp,
        animationSpec = if (reduceMotion) snap() else MaterialTheme.motionScheme.fastSpatialSpec(),
        label = "lyricsTrackCardCorner"
    )
    val cardCorner = safeNonNegativeDp(cardCornerRaw, min = 12.dp)
    val headerBg by animateColorAsState(
        targetValue = if (cardExpanded) {
            MaterialTheme.colorScheme.surfaceContainerLow
        } else {
            MaterialTheme.colorScheme.surfaceContainer
        },
        animationSpec = if (reduceMotion) snap() else MaterialTheme.motionScheme.fastEffectsSpec(),
        label = "lyricsTrackHeaderBg"
    )
    val headerInteraction = remember { MutableInteractionSource() }

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        shape = RoundedCornerShape(cardCorner),
        color = headerBg,
        border = BorderStroke(0.75.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.52f))
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            // Expressive Collapsible Header Bar (no duplicate "曲目信息" label)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(
                        interactionSource = headerInteraction,
                        indication = ripple()
                    ) { cardExpanded = !cardExpanded }
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.primaryContainer,
                    modifier = Modifier.size(30.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Rounded.Album,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.size(17.dp)
                        )
                    }
                }
                Text(
                    text = info.headerTitle.ifBlank { "曲目信息" },
                    style = MaterialTheme.typography.titleSmall.copy(
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 0.2.sp
                    ),
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f)
                )
                if (info.primaryTracks.size > 1) {
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.72f)
                    ) {
                        Text(
                            text = "${info.primaryTracks.size} 曲",
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                        )
                    }
                }
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.78f),
                    modifier = Modifier.size(28.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Rounded.ExpandMore,
                            contentDescription = if (cardExpanded) "收起曲目信息" else "展开曲目信息",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier
                                .size(18.dp)
                                .rotate(headerChevronRotation)
                        )
                    }
                }
            }

            // Expandable Body
            AnimatedVisibility(
                visible = cardExpanded,
                enter = if (reduceMotion) fadeIn(snap()) else {
                    expandVertically(
                        animationSpec = MaterialTheme.motionScheme.defaultSpatialSpec(),
                        expandFrom = Alignment.Top
                    ) + fadeIn(animationSpec = MaterialTheme.motionScheme.fastEffectsSpec())
                },
                exit = if (reduceMotion) fadeOut(snap()) else {
                    shrinkVertically(
                        animationSpec = MaterialTheme.motionScheme.fastSpatialSpec(),
                        shrinkTowards = Alignment.Top
                    ) + fadeOut(animationSpec = MaterialTheme.motionScheme.fastEffectsSpec())
                }
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 14.dp, end = 14.dp, bottom = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    info.primaryTracks.forEachIndexed { idx, track ->
                        PrimaryTrackHeroSection(
                            track = track,
                            fontScale = fontScale,
                            revealedHeimuIds = revealedHeimuIds,
                            onToggleHeimu = onToggleHeimu,
                            onWikiLinkClick = onWikiLinkClick,
                            onRedLinkClick = onRedLinkClick,
                            onExternalLinkClick = onExternalLinkClick,
                            onFootnoteClick = onFootnoteClick,
                            onImageClick = onImageClick
                        )
                        if (idx < info.primaryTracks.lastIndex) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 2.dp)
                                    .background(MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))
                                    .size(height = 1.dp, width = 1.dp)
                            )
                        }
                    }

                    // Expandable Other Versions Drawer
                    if (info.otherVersions.isNotEmpty()) {
                        OtherVersionsSection(
                            label = info.otherVersionsLabel,
                            versions = info.otherVersions,
                            expanded = variantsExpanded,
                            showAll = showAllVariants,
                            reduceMotion = reduceMotion,
                            fontScale = fontScale,
                            revealedHeimuIds = revealedHeimuIds,
                            onToggleExpanded = { variantsExpanded = !variantsExpanded },
                            onToggleShowAll = { showAllVariants = !showAllVariants },
                            onToggleHeimu = onToggleHeimu,
                            onWikiLinkClick = onWikiLinkClick,
                            onRedLinkClick = onRedLinkClick,
                            onExternalLinkClick = onExternalLinkClick,
                            onFootnoteClick = onFootnoteClick,
                            onImageClick = onImageClick
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PrimaryTrackHeroSection(
    track: LyricsTrackEntry,
    fontScale: Float,
    revealedHeimuIds: Set<String>,
    onToggleHeimu: (String) -> Unit,
    onWikiLinkClick: (String) -> Unit,
    onRedLinkClick: (String) -> Unit,
    onExternalLinkClick: (String) -> Unit,
    onFootnoteClick: (String) -> Unit,
    onImageClick: (GalleryImage) -> Unit
) {
    val coverInteraction = remember(track.coverUrl) { MutableInteractionSource() }
    val titleInteraction = remember(track.titleTarget, track.titlePlain) { MutableInteractionSource() }
    val onRequestMusicSearch = LocalMusicSearchRequester.current
    val musicSearchRequest = remember(track) { MusicPlatformSearchHelper.fromLyricsTrack(track) }

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Hero Row: Square Album Cover + Track Title + Pills + Album Link
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            verticalAlignment = Alignment.Top
        ) {
            if (!track.coverUrl.isNullOrBlank()) {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)),
                    modifier = Modifier
                        .size(88.dp)
                        .expressivePressMotion(coverInteraction)
                        .clip(RoundedCornerShape(16.dp))
                        .clickable(
                            interactionSource = coverInteraction,
                            indication = ripple()
                        ) {
                            onImageClick(
                                GalleryImage(
                                    thumbnailUrl = track.coverUrl,
                                    fullUrl = track.coverFullUrl ?: track.coverUrl,
                                    caption = track.coverTitle.ifBlank { track.titlePlain }
                                )
                            )
                        }
                ) {
                    AsyncImage(
                        model = track.coverUrl,
                        contentDescription = track.coverTitle.ifBlank { track.titlePlain },
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.size(88.dp)
                    )
                }
            } else {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.6f),
                    modifier = Modifier.size(64.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Rounded.MusicNote,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.size(28.dp)
                        )
                    }
                }
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(7.dp)
            ) {
                val hasTarget = !track.titleTarget.isNullOrBlank()
                Text(
                    text = track.titlePlain.ifBlank { "未知曲目" },
                    style = MaterialTheme.typography.titleMedium.copy(
                        fontWeight = FontWeight.ExtraBold,
                        lineHeight = (22f * fontScale).sp
                    ),
                    color = when {
                        track.titleIsRedLink -> MaterialTheme.colorScheme.error
                        hasTarget -> MaterialTheme.colorScheme.primary
                        else -> MaterialTheme.colorScheme.onSurface
                    },
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                    modifier = if (hasTarget) {
                        Modifier
                            .expressivePressMotion(titleInteraction)
                            .clip(RoundedCornerShape(8.dp))
                            .clickable(
                                interactionSource = titleInteraction,
                                indication = ripple()
                            ) {
                                val target = track.titleTarget ?: return@clickable
                                if (track.titleIsRedLink) onRedLinkClick(target) else onWikiLinkClick(target)
                            }
                    } else {
                        Modifier
                    }
                )

                // Duration, Release Date & Music Search Pills
                if (track.duration.isNotBlank() || track.releaseDate.isNotBlank() || (onRequestMusicSearch != null && musicSearchRequest != null)) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        if (onRequestMusicSearch != null && musicSearchRequest != null) {
                            MusicSearchTonalPillButton(
                                label = "搜歌",
                                onClick = { onRequestMusicSearch(musicSearchRequest) }
                            )
                        }
                        if (track.duration.isNotBlank()) {
                            Surface(
                                shape = CircleShape,
                                color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.8f)
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Schedule,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                        modifier = Modifier.size(12.dp)
                                    )
                                    Text(
                                        text = track.duration,
                                        style = MaterialTheme.typography.labelSmall.copy(
                                            fontFamily = ThbCodeFontFamily,
                                            fontWeight = FontWeight.SemiBold
                                        ),
                                        color = MaterialTheme.colorScheme.onSecondaryContainer
                                    )
                                }
                            }
                        }
                        if (track.releaseDate.isNotBlank()) {
                            Surface(
                                shape = CircleShape,
                                color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.72f)
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.CalendarToday,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onTertiaryContainer,
                                        modifier = Modifier.size(11.dp)
                                    )
                                    Text(
                                        text = track.releaseDate,
                                        style = MaterialTheme.typography.labelSmall.copy(
                                            fontWeight = FontWeight.Medium
                                        ),
                                        color = MaterialTheme.colorScheme.onTertiaryContainer
                                    )
                                }
                            }
                        }
                    }
                }

                // Album Line (cleanly separated from duration & date)
                if (track.albumSpans.isNotEmpty()) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Album,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.75f),
                            modifier = Modifier.size(14.dp)
                        )
                        WikiRichText(
                            spans = track.albumSpans,
                            style = MaterialTheme.typography.bodyMedium.copy(
                                fontWeight = FontWeight.SemiBold
                            ),
                            fontScale = fontScale,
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

        // MD3E Segmented Credits Stack (2.dp segmented gap, outer large / inner 4.dp corners)
        if (track.fields.isNotEmpty()) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)
            ) {
                track.fields.forEachIndexed { idx, field ->
                    WikiSegmentedItemContainer(
                        index = idx,
                        count = track.fields.size,
                        containerColor = MaterialTheme.colorScheme.surfaceContainerLowest
                    ) {
                        TrackCreditRow(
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

        // Lossless fallback for any extra non-key:value lines
        track.extraLines.forEach { spans ->
            WikiRichText(
                spans = spans,
                style = MaterialTheme.typography.bodySmall,
                fontScale = fontScale,
                revealedHeimuIds = revealedHeimuIds,
                onToggleHeimu = onToggleHeimu,
                onWikiLinkClick = onWikiLinkClick,
                onRedLinkClick = onRedLinkClick,
                onExternalLinkClick = onExternalLinkClick,
                onFootnoteClick = onFootnoteClick,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp)
            )
        }
    }
}

@Composable
private fun TrackCreditRow(
    field: LyricsTrackField,
    fontScale: Float,
    revealedHeimuIds: Set<String>,
    onToggleHeimu: (String) -> Unit,
    onWikiLinkClick: (String) -> Unit,
    onRedLinkClick: (String) -> Unit,
    onExternalLinkClick: (String) -> Unit,
    onFootnoteClick: (String) -> Unit
) {
    val (chipBg, chipFg) = when (field.label) {
        "社团", "原曲" -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f) to
            MaterialTheme.colorScheme.onPrimaryContainer
        "演唱", "人声", "编曲", "作词", "谱曲" -> MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.68f) to
            MaterialTheme.colorScheme.onSecondaryContainer
        "再编曲", "演奏", "混音", "母带" -> MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.68f) to
            MaterialTheme.colorScheme.onTertiaryContainer
        else -> MaterialTheme.colorScheme.surfaceContainerHigh to
            MaterialTheme.colorScheme.onSurfaceVariant
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Surface(
            shape = RoundedCornerShape(8.dp),
            color = chipBg,
            modifier = Modifier.widthIn(min = 50.dp)
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
            ) {
                Text(
                    text = field.label,
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                    color = chipFg,
                    maxLines = 1
                )
            }
        }
        WikiRichText(
            spans = field.spans,
            style = MaterialTheme.typography.bodyMedium,
            fontScale = fontScale,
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

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun OtherVersionsSection(
    label: String,
    versions: List<LyricsTrackEntry>,
    expanded: Boolean,
    showAll: Boolean,
    reduceMotion: Boolean,
    fontScale: Float,
    revealedHeimuIds: Set<String>,
    onToggleExpanded: () -> Unit,
    onToggleShowAll: () -> Unit,
    onToggleHeimu: (String) -> Unit,
    onWikiLinkClick: (String) -> Unit,
    onRedLinkClick: (String) -> Unit,
    onExternalLinkClick: (String) -> Unit,
    onFootnoteClick: (String) -> Unit,
    onImageClick: (GalleryImage) -> Unit
) {
    val toggleInteraction = remember { MutableInteractionSource() }
    val chevronRotation by animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        animationSpec = if (reduceMotion) snap() else MaterialTheme.motionScheme.fastSpatialSpec(),
        label = "otherVersionsChevron"
    )
    val barBg by animateColorAsState(
        targetValue = if (expanded) {
            MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.72f)
        } else {
            MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.82f)
        },
        animationSpec = if (reduceMotion) snap() else MaterialTheme.motionScheme.fastEffectsSpec(),
        label = "otherVersionsBarBg"
    )
    val barCornerRaw by animateDpAsState(
        targetValue = if (expanded) 14.dp else 18.dp,
        animationSpec = if (reduceMotion) snap() else MaterialTheme.motionScheme.fastSpatialSpec(),
        label = "otherVersionsBarCorner"
    )
    val barCorner = safeNonNegativeDp(barCornerRaw, min = 8.dp)

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Surface(
            shape = RoundedCornerShape(barCorner),
            color = barBg,
            modifier = Modifier
                .fillMaxWidth()
                .expressivePressMotion(toggleInteraction)
                .clip(RoundedCornerShape(barCorner))
                .clickable(
                    interactionSource = toggleInteraction,
                    indication = ripple()
                ) { onToggleExpanded() }
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.LibraryMusic,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(17.dp)
                )
                Text(
                    text = label.ifBlank { "其他版本" },
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f)
                )
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.88f)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        val motionScheme = MaterialTheme.motionScheme
                        AnimatedContent(
                            targetState = expanded,
                            transitionSpec = {
                                if (reduceMotion) {
                                    fadeIn(snap()) togetherWith fadeOut(snap())
                                } else {
                                    (fadeIn(motionScheme.fastEffectsSpec()) +
                                        slideInVertically(motionScheme.fastSpatialSpec()) { it / 3 }) togetherWith
                                        (fadeOut(motionScheme.fastEffectsSpec()) +
                                            slideOutVertically(motionScheme.fastSpatialSpec()) { -it / 3 })
                                }
                            },
                            label = "otherVersionsCountLabel"
                        ) { isExp ->
                            Text(
                                text = if (isExp) "收起" else "展开 · ${versions.size}",
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                        Icon(
                            imageVector = Icons.Rounded.ExpandMore,
                            contentDescription = if (expanded) "收起其他版本" else "展开其他版本",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier
                                .size(16.dp)
                                .rotate(chevronRotation)
                        )
                    }
                }
            }
        }

        AnimatedVisibility(
            visible = expanded,
            enter = if (reduceMotion) fadeIn(snap()) else {
                expandVertically(
                    animationSpec = MaterialTheme.motionScheme.defaultSpatialSpec(),
                    expandFrom = Alignment.Top
                ) + fadeIn(animationSpec = MaterialTheme.motionScheme.fastEffectsSpec())
            },
            exit = if (reduceMotion) fadeOut(snap()) else {
                shrinkVertically(
                    animationSpec = MaterialTheme.motionScheme.fastSpatialSpec(),
                    shrinkTowards = Alignment.Top
                ) + fadeOut(animationSpec = MaterialTheme.motionScheme.fastEffectsSpec())
            }
        ) {
            val visibleVersions = if (showAll || versions.size <= INITIAL_VISIBLE_VARIANTS) {
                versions
            } else {
                versions.take(INITIAL_VISIBLE_VARIANTS)
            }
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)
                ) {
                    visibleVersions.forEachIndexed { idx, variant ->
                        WikiSegmentedItemContainer(
                            index = idx,
                            count = visibleVersions.size,
                            containerColor = MaterialTheme.colorScheme.surfaceContainerLowest
                        ) {
                            VariantTrackRow(
                                variant = variant,
                                fontScale = fontScale,
                                revealedHeimuIds = revealedHeimuIds,
                                onToggleHeimu = onToggleHeimu,
                                onWikiLinkClick = onWikiLinkClick,
                                onRedLinkClick = onRedLinkClick,
                                onExternalLinkClick = onExternalLinkClick,
                                onFootnoteClick = onFootnoteClick,
                                onImageClick = onImageClick
                            )
                        }
                    }
                }

                if (versions.size > INITIAL_VISIBLE_VARIANTS) {
                    val moreInteraction = remember { MutableInteractionSource() }
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.65f),
                        modifier = Modifier
                            .align(Alignment.CenterHorizontally)
                            .expressivePressMotion(moreInteraction)
                            .clip(CircleShape)
                            .clickable(
                                interactionSource = moreInteraction,
                                indication = ripple()
                            ) { onToggleShowAll() }
                    ) {
                        Text(
                            text = if (showAll) {
                                "收起部分版本"
                            } else {
                                "显示全部 ${versions.size} 个版本 (+${versions.size - INITIAL_VISIBLE_VARIANTS})"
                            },
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 7.dp)
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun VariantTrackRow(
    variant: LyricsTrackEntry,
    fontScale: Float,
    revealedHeimuIds: Set<String>,
    onToggleHeimu: (String) -> Unit,
    onWikiLinkClick: (String) -> Unit,
    onRedLinkClick: (String) -> Unit,
    onExternalLinkClick: (String) -> Unit,
    onFootnoteClick: (String) -> Unit,
    onImageClick: (GalleryImage) -> Unit
) {
    val coverInteraction = remember(variant.coverUrl) { MutableInteractionSource() }
    val titleInteraction = remember(variant.titleTarget, variant.titlePlain) { MutableInteractionSource() }
    val onRequestMusicSearch = LocalMusicSearchRequester.current
    val variantSearchRequest = remember(variant) { MusicPlatformSearchHelper.fromLyricsTrack(variant) }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.Top
    ) {
        if (!variant.coverUrl.isNullOrBlank()) {
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)),
                modifier = Modifier
                    .size(46.dp)
                    .expressivePressMotion(coverInteraction)
                    .clip(RoundedCornerShape(10.dp))
                    .clickable(
                        interactionSource = coverInteraction,
                        indication = ripple()
                    ) {
                        onImageClick(
                            GalleryImage(
                                thumbnailUrl = variant.coverUrl,
                                fullUrl = variant.coverFullUrl ?: variant.coverUrl,
                                caption = variant.coverTitle.ifBlank { variant.titlePlain }
                            )
                        )
                    }
            ) {
                AsyncImage(
                    model = variant.coverUrl,
                    contentDescription = variant.coverTitle.ifBlank { variant.titlePlain },
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.size(46.dp)
                )
            }
        } else {
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                modifier = Modifier.size(46.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Rounded.MusicNote,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                val hasTarget = !variant.titleTarget.isNullOrBlank()
                Text(
                    text = variant.titlePlain.ifBlank { "未知版本" },
                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold),
                    color = when {
                        variant.titleIsRedLink -> MaterialTheme.colorScheme.error
                        hasTarget -> MaterialTheme.colorScheme.primary
                        else -> MaterialTheme.colorScheme.onSurface
                    },
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .weight(1f)
                        .then(
                            if (hasTarget) {
                                Modifier
                                    .expressivePressMotion(titleInteraction)
                                    .clip(RoundedCornerShape(6.dp))
                                    .clickable(
                                        interactionSource = titleInteraction,
                                        indication = ripple()
                                    ) {
                                        val target = variant.titleTarget ?: return@clickable
                                        if (variant.titleIsRedLink) onRedLinkClick(target) else onWikiLinkClick(target)
                                    }
                            } else {
                                Modifier
                            }
                        )
                )
                if (onRequestMusicSearch != null && variantSearchRequest != null) {
                    MusicSearchMicroIconButton(
                        onClick = { onRequestMusicSearch(variantSearchRequest) }
                    )
                }
                if (variant.duration.isNotBlank()) {
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.65f)
                    ) {
                        Text(
                            text = variant.duration,
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontFamily = ThbCodeFontFamily,
                                fontSize = 10.sp
                            ),
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                }
            }

            if (variant.albumSpans.isNotEmpty() || variant.releaseDate.isNotBlank()) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(3.dp),
                    itemVerticalAlignment = Alignment.CenterVertically
                ) {
                    if (variant.albumSpans.isNotEmpty()) {
                        WikiRichText(
                            spans = variant.albumSpans,
                            style = MaterialTheme.typography.bodySmall,
                            fontScale = fontScale,
                            revealedHeimuIds = revealedHeimuIds,
                            onToggleHeimu = onToggleHeimu,
                            onWikiLinkClick = onWikiLinkClick,
                            onRedLinkClick = onRedLinkClick,
                            onExternalLinkClick = onExternalLinkClick,
                            onFootnoteClick = onFootnoteClick
                        )
                    }
                    if (variant.releaseDate.isNotBlank()) {
                        Text(
                            text = variant.releaseDate,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f)
                        )
                    }
                }
            }

            variant.fields.forEach { field ->
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "${field.label}:",
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    WikiRichText(
                        spans = field.spans,
                        style = MaterialTheme.typography.bodySmall,
                        fontScale = fontScale,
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
}
