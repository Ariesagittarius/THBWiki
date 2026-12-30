package cc.thbwiki.reader.ui.components.templates

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.SmartDisplay
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SplitButtonDefaults
import androidx.compose.material3.SplitButtonLayout
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import cc.thbwiki.reader.data.model.WikiBlock
import cc.thbwiki.reader.data.network.BilibiliVideoMeta
import cc.thbwiki.reader.data.network.BilibiliVideoMetadataFetcher
import cc.thbwiki.reader.ui.components.expressivePressMotion
import cc.thbwiki.reader.ui.theme.LocalThbReduceMotion
import coil.compose.AsyncImage
import coil.request.ImageRequest

/**
 * Pure-native Material 3 Expressive 16:9 Cinema Video Card for embedded YouTube / Bilibili / Nico videos.
 * Features an organic [MaterialShapes.Cookie9Sided] play emblem, tactile press physics, and an
 * official [SplitButtonLayout] mirror selector when multiple video platforms are available.
 */
@Composable
fun ExpressiveVideoCard(
    video: WikiBlock.VideoCard,
    onOpenUrl: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val primaryLink = video.links.firstOrNull() ?: return
    val isAudioOnlyEmbed = video.thumbnailUrl.isNullOrBlank() &&
        video.links.all { it.platform == "SoundCloud" || it.platform == "网易云音乐" || it.platform == "BandLab" }

    if (isAudioOnlyEmbed) {
        val cardInteraction = remember(primaryLink.watchUrl) { MutableInteractionSource() }
        Surface(
            shape = MaterialTheme.shapes.large,
            color = MaterialTheme.colorScheme.surfaceContainerLowest,
            border = BorderStroke(0.75.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)),
            modifier = modifier
                .fillMaxWidth()
                .padding(vertical = 6.dp)
                .expressivePressMotion(cardInteraction)
                .clip(MaterialTheme.shapes.large)
                .clickable(
                    interactionSource = cardInteraction,
                    indication = androidx.compose.material3.ripple()
                ) { onOpenUrl(primaryLink.watchUrl) }
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Surface(
                    shape = MaterialShapes.Cookie6Sided.toShape(),
                    color = MaterialTheme.colorScheme.tertiaryContainer,
                    modifier = Modifier.size(46.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Rounded.PlayArrow,
                            contentDescription = "打开试听",
                            tint = MaterialTheme.colorScheme.onTertiaryContainer,
                            modifier = Modifier.size(24.dp)
                        )
                    }
                }
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = primaryLink.label,
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "前往 ${primaryLink.platform} 外部试听",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
        return
    }

    val reduceMotion = LocalThbReduceMotion.current
    val context = LocalContext.current
    val thumbInteraction = remember(primaryLink.watchUrl) { MutableInteractionSource() }
    var mirrorMenuExpanded by remember { mutableStateOf(false) }
    val arrowRotation by animateFloatAsState(
        targetValue = if (mirrorMenuExpanded) 180f else 0f,
        animationSpec = if (reduceMotion) snap() else MaterialTheme.motionScheme.fastSpatialSpec(),
        label = "videoMirrorArrow"
    )

    // Viewport-lazy Bilibili cover lookup when the wiki DOM did not embed a static thumbnail
    val biliWatchUrl = remember(video.links) {
        video.links.firstOrNull {
            it.platform.equals("Bilibili", ignoreCase = true) ||
                it.watchUrl.contains("bilibili.com", ignoreCase = true)
        }?.watchUrl
    }
    var lazyBiliMeta by remember(biliWatchUrl) {
        mutableStateOf<BilibiliVideoMeta?>(
            if (video.thumbnailUrl.isNullOrBlank() && biliWatchUrl != null) {
                BilibiliVideoMetadataFetcher.getCached(biliWatchUrl)
            } else null
        )
    }
    LaunchedEffect(video.thumbnailUrl, biliWatchUrl) {
        if (video.thumbnailUrl.isNullOrBlank() && biliWatchUrl != null && lazyBiliMeta == null) {
            lazyBiliMeta = BilibiliVideoMetadataFetcher.fetchIfNeeded(biliWatchUrl)
        }
    }
    val resolvedThumbUrl = video.thumbnailUrl?.takeIf { it.isNotBlank() } ?: lazyBiliMeta?.coverUrl
    val isBiliThumb = video.thumbnailUrl.isNullOrBlank() && lazyBiliMeta?.coverUrl != null
    val resolvedTitle = remember(video.title, lazyBiliMeta) {
        val fetchedTitle = lazyBiliMeta?.title?.takeIf { it.isNotBlank() }
        if (fetchedTitle != null && (video.title.isBlank() || video.title.startsWith("Bilibili") || video.title.startsWith("哔哩哔哩") || video.title.startsWith("视频"))) {
            fetchedTitle
        } else {
            video.title
        }
    }

    Surface(
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
        border = BorderStroke(0.75.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)),
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp)
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(16f / 9f)
                    .expressivePressMotion(thumbInteraction, pressedScale = 0.985f)
                    .background(
                        Brush.linearGradient(
                            listOf(
                                MaterialTheme.colorScheme.primary.copy(alpha = 0.82f),
                                MaterialTheme.colorScheme.tertiary.copy(alpha = 0.78f)
                            )
                        )
                    )
                    .clickable(
                        interactionSource = thumbInteraction,
                        indication = androidx.compose.material3.ripple()
                    ) { onOpenUrl(primaryLink.watchUrl) },
                contentAlignment = Alignment.Center
            ) {
                if (!resolvedThumbUrl.isNullOrBlank()) {
                    val thumbRequest = remember(resolvedThumbUrl, isBiliThumb) {
                        ImageRequest.Builder(context)
                            .data(resolvedThumbUrl)
                            .apply {
                                if (isBiliThumb) {
                                    addHeader("Referer", BilibiliVideoMetadataFetcher.BILIBILI_REFERER)
                                }
                            }
                            .crossfade(!reduceMotion)
                            .build()
                    }
                    AsyncImage(
                        model = thumbRequest,
                        contentDescription = resolvedTitle,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                }
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                0.0f to Color.Black.copy(alpha = 0.25f),
                                0.5f to Color.Black.copy(alpha = 0.12f),
                                1.0f to Color.Black.copy(alpha = 0.52f)
                            )
                        )
                )

                Surface(
                    shape = CircleShape,
                    color = Color.Black.copy(alpha = 0.50f),
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(14.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 11.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.SmartDisplay,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(15.dp)
                        )
                        Text(
                            text = resolvedTitle,
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                            color = Color.White,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                // MD3E organic scalloped play emblem
                Surface(
                    shape = MaterialShapes.Cookie9Sided.toShape(),
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.94f),
                    shadowElevation = 6.dp,
                    modifier = Modifier.size(64.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Rounded.PlayArrow,
                            contentDescription = "播放视频",
                            tint = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.size(34.dp)
                        )
                    }
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                if (video.links.size == 1) {
                    FilledTonalButton(
                        onClick = { onOpenUrl(primaryLink.watchUrl) },
                        colors = ButtonDefaults.filledTonalButtonColors(
                            containerColor = MaterialTheme.colorScheme.primaryContainer,
                            contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                        ),
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.PlayArrow,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = primaryLink.label,
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold)
                        )
                        Spacer(Modifier.width(5.dp))
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                            contentDescription = null,
                            modifier = Modifier.size(14.dp)
                        )
                    }
                } else {
                    val splitColors = ButtonDefaults.filledTonalButtonColors(
                        containerColor = MaterialTheme.colorScheme.primaryContainer,
                        contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                    Box {
                        SplitButtonLayout(
                            leadingButton = {
                                SplitButtonDefaults.TonalLeadingButton(
                                    onClick = { onOpenUrl(primaryLink.watchUrl) },
                                    colors = splitColors
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.PlayArrow,
                                        contentDescription = null,
                                        modifier = Modifier.size(SplitButtonDefaults.LeadingIconSize)
                                    )
                                    Spacer(Modifier.width(6.dp))
                                    Text(
                                        text = primaryLink.label,
                                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold)
                                    )
                                }
                            },
                            trailingButton = {
                                SplitButtonDefaults.TonalTrailingButton(
                                    checked = mirrorMenuExpanded,
                                    onCheckedChange = { mirrorMenuExpanded = it },
                                    colors = splitColors
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.KeyboardArrowDown,
                                        contentDescription = "选择其他视频源",
                                        modifier = Modifier
                                            .size(SplitButtonDefaults.TrailingIconSize)
                                            .rotate(arrowRotation)
                                    )
                                }
                            }
                        )

                        DropdownMenu(
                            expanded = mirrorMenuExpanded,
                            onDismissRequest = { mirrorMenuExpanded = false }
                        ) {
                            video.links.forEach { link ->
                                DropdownMenuItem(
                                    text = {
                                        Text(
                                            text = link.label,
                                            fontWeight = FontWeight.Medium
                                        )
                                    },
                                    leadingIcon = {
                                        Icon(
                                            imageVector = Icons.Rounded.SmartDisplay,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    },
                                    trailingIcon = {
                                        Icon(
                                            imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                                            contentDescription = null,
                                            modifier = Modifier.size(15.dp)
                                        )
                                    },
                                    onClick = {
                                        mirrorMenuExpanded = false
                                        onOpenUrl(link.watchUrl)
                                    }
                                )
                            }
                        }
                    }

                    Text(
                        text = "${video.links.size} 个视频源",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}
