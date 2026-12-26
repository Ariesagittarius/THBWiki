package cc.thbwiki.reader.ui.components.templates

import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.snap
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cc.thbwiki.reader.data.model.BilingualEntry
import cc.thbwiki.reader.data.model.GalleryImage
import cc.thbwiki.reader.ui.components.WikiConnectedModeGroup
import cc.thbwiki.reader.ui.components.expressivePressMotion
import cc.thbwiki.reader.ui.theme.LocalThbReduceMotion
import coil.compose.AsyncImage

/**
 * Shared bilingual display mode across all sections of a manga/interview page
 * (0 = 中日对照, 1 = 仅中译, 2 = 仅日文) so switching once updates every page section.
 */
private object BilingualDisplayModeState {
    var mode by mutableIntStateOf(0)
}

/**
 * Material 3 Expressive Bilingual Interview / Translation Table Reader (`翻译表`).
 * Supports instant toggle between 中日对照 / 仅中译 / 仅日文 with editorial photos, manga dialogues & scene bars.
 */
@Composable
fun BilingualSectionView(
    entries: List<BilingualEntry>,
    fontScale: Float,
    onImageClick: (GalleryImage) -> Unit,
    modifier: Modifier = Modifier
) {
    val mode = BilingualDisplayModeState.mode
    val reduceMotion = LocalThbReduceMotion.current

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp)
            .animateContentSize(
                animationSpec = if (reduceMotion) snap() else MaterialTheme.motionScheme.defaultSpatialSpec()
            ),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        WikiConnectedModeGroup(
            options = listOf("中日对照", "仅中译", "仅日文"),
            selectedIndex = mode,
            onSelect = { BilingualDisplayModeState.mode = it },
            fillWidth = true,
            modifier = Modifier.fillMaxWidth()
        )

        entries.forEach { entry ->
            when (entry) {
                is BilingualEntry.Heading -> {
                    Surface(
                        shape = MaterialTheme.shapes.medium,
                        color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            if (mode != 2 && entry.zh.isNotBlank()) {
                                Text(
                                    text = entry.zh,
                                    style = MaterialTheme.typography.titleMedium.copy(
                                        fontWeight = FontWeight.ExtraBold,
                                        lineHeight = (24f * fontScale).sp
                                    ),
                                    color = MaterialTheme.colorScheme.onSecondaryContainer
                                )
                            }
                            if (mode != 1 && entry.ja.isNotBlank()) {
                                Text(
                                    text = entry.ja,
                                    style = if (mode == 2) {
                                        MaterialTheme.typography.titleMedium.copy(
                                            fontWeight = FontWeight.ExtraBold,
                                            lineHeight = (24f * fontScale).sp
                                        )
                                    } else {
                                        MaterialTheme.typography.bodySmall.copy(
                                            lineHeight = (19f * fontScale).sp
                                        )
                                    },
                                    color = if (mode == 2) {
                                        MaterialTheme.colorScheme.onSecondaryContainer
                                    } else {
                                        MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.78f)
                                    }
                                )
                            }
                        }
                    }
                }

                is BilingualEntry.Media -> {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        val mediaInteraction = remember(entry.image.thumbnailUrl) { MutableInteractionSource() }
                        AsyncImage(
                            model = entry.image.thumbnailUrl,
                            contentDescription = entry.captionZh.ifBlank { entry.captionJa },
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 160.dp, max = 260.dp)
                                .expressivePressMotion(mediaInteraction)
                                .clip(MaterialTheme.shapes.large)
                                .background(MaterialTheme.colorScheme.surfaceContainerLow)
                                .clickable(
                                    interactionSource = mediaInteraction,
                                    indication = androidx.compose.material3.ripple()
                                ) { onImageClick(entry.image) }
                        )
                        if (mode != 2 && entry.captionZh.isNotBlank()) {
                            Text(
                                text = entry.captionZh,
                                style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.padding(horizontal = 8.dp)
                            )
                        }
                        if (mode != 1 && entry.captionJa.isNotBlank()) {
                            Text(
                                text = entry.captionJa,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.76f),
                                textAlign = TextAlign.Center,
                                modifier = Modifier.padding(horizontal = 8.dp)
                            )
                        }
                    }
                }

                is BilingualEntry.BoxedNote -> {
                    Surface(
                        shape = MaterialTheme.shapes.medium,
                        color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.42f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            if (mode != 2 && entry.zh.isNotBlank()) {
                                Text(
                                    text = entry.zh,
                                    style = MaterialTheme.typography.bodyMedium.copy(
                                        fontSize = (14.5f * fontScale).sp,
                                        lineHeight = (23f * fontScale).sp
                                    ),
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                            if (mode == 0 && entry.zh.isNotBlank() && entry.ja.isNotBlank()) {
                                HorizontalDivider(
                                    thickness = 0.5.dp,
                                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)
                                )
                            }
                            if (mode != 1 && entry.ja.isNotBlank()) {
                                Text(
                                    text = entry.ja,
                                    style = MaterialTheme.typography.bodySmall.copy(
                                        fontSize = (if (mode == 2) 14.5f else 13f * fontScale).sp,
                                        lineHeight = (21f * fontScale).sp
                                    ),
                                    color = if (mode == 2) {
                                        MaterialTheme.colorScheme.onSurface
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    }
                                )
                            }
                        }
                    }
                }

                is BilingualEntry.StageDirection -> {
                    Surface(
                        shape = MaterialTheme.shapes.small,
                        color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.78f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = entry.text,
                            style = MaterialTheme.typography.bodyMedium.copy(
                                fontWeight = FontWeight.Medium,
                                fontSize = (13.5f * fontScale).sp,
                                lineHeight = (20f * fontScale).sp
                            ),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 10.dp)
                        )
                    }
                }

                is BilingualEntry.Dialogue -> {
                    val speakerHash = kotlin.math.abs(entry.speaker.hashCode()) % 3
                    val badgeBg = when (speakerHash) {
                        0 -> MaterialTheme.colorScheme.primaryContainer
                        1 -> MaterialTheme.colorScheme.secondaryContainer
                        else -> MaterialTheme.colorScheme.tertiaryContainer
                    }
                    val badgeFg = when (speakerHash) {
                        0 -> MaterialTheme.colorScheme.onPrimaryContainer
                        1 -> MaterialTheme.colorScheme.onSecondaryContainer
                        else -> MaterialTheme.colorScheme.onTertiaryContainer
                    }
                    Surface(
                        shape = MaterialTheme.shapes.medium,
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Surface(
                                shape = CircleShape,
                                color = badgeBg
                            ) {
                                Text(
                                    text = entry.speaker,
                                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                    color = badgeFg,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                )
                            }
                            if (mode != 2 && entry.zh.isNotBlank()) {
                                Text(
                                    text = entry.zh,
                                    style = MaterialTheme.typography.bodyLarge.copy(
                                        fontSize = (15.5f * fontScale).sp,
                                        lineHeight = (25f * fontScale).sp
                                    ),
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                            if (mode != 1 && entry.ja.isNotBlank()) {
                                val showRail = mode == 0 && entry.zh.isNotBlank()
                                Text(
                                    text = entry.ja,
                                    style = MaterialTheme.typography.bodyMedium.copy(
                                        fontSize = (if (mode == 2) 15.5f else 13.5f * fontScale).sp,
                                        lineHeight = (if (mode == 2) 25f else 21f * fontScale).sp
                                    ),
                                    color = if (mode == 2) {
                                        MaterialTheme.colorScheme.onSurface
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .then(
                                            if (showRail) {
                                                Modifier
                                                    .drawBehind {
                                                        val barW = 2.5.dp.toPx()
                                                        val radius = barW / 2f
                                                        drawRoundRect(
                                                            color = badgeBg,
                                                            topLeft = Offset.Zero,
                                                            size = Size(barW, size.height),
                                                            cornerRadius = CornerRadius(radius, radius)
                                                        )
                                                    }
                                                    .padding(start = 12.5.dp)
                                            } else {
                                                Modifier
                                            }
                                        )
                                )
                            }
                        }
                    }
                }

                is BilingualEntry.Paragraph -> {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        if (mode != 2 && entry.zh.isNotBlank()) {
                            Text(
                                text = entry.zh,
                                style = MaterialTheme.typography.bodyLarge.copy(
                                    fontSize = (15.5f * fontScale).sp,
                                    lineHeight = (26f * fontScale).sp
                                ),
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                        if (mode != 1 && entry.ja.isNotBlank()) {
                            val railColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.8f)
                            Text(
                                text = entry.ja,
                                style = MaterialTheme.typography.bodyMedium.copy(
                                    fontSize = (if (mode == 2) 15.5f else 13.5f * fontScale).sp,
                                    lineHeight = (if (mode == 2) 26f else 22f * fontScale).sp
                                ),
                                color = if (mode == 2) {
                                    MaterialTheme.colorScheme.onSurface
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .then(
                                        if (mode == 0) {
                                            Modifier
                                                .drawBehind {
                                                    val barW = 2.5.dp.toPx()
                                                    val radius = barW / 2f
                                                    drawRoundRect(
                                                        color = railColor,
                                                        topLeft = Offset.Zero,
                                                        size = Size(barW, size.height),
                                                        cornerRadius = CornerRadius(radius, radius)
                                                    )
                                                }
                                                .padding(start = 12.5.dp)
                                        } else {
                                            Modifier
                                        }
                                    )
                            )
                        }
                    }
                }
            }
        }
    }
}
