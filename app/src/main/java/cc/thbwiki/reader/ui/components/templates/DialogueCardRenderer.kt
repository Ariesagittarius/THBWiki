package cc.thbwiki.reader.ui.components.templates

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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import cc.thbwiki.reader.data.model.DialogueBubbleStyle
import cc.thbwiki.reader.data.model.GalleryImage
import cc.thbwiki.reader.data.model.WikiBlock
import cc.thbwiki.reader.ui.components.WikiRichText
import coil.compose.AsyncImage

/**
 * Decoupled renderer for THBWiki NS 508 stage cues (`dialogue-status` / `dialogue-text`)
 * and dialogue cards (`dialogue-card`), including `模板:简单对话Beta` tags, reversed avatars,
 * and `bb-sharp` / `bb-cloud` / `bb-cloudgray` speech/thought bubble variants.
 */
@Composable
fun StageCueDivider(
    cue: WikiBlock.StageCue,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        HorizontalDivider(
            modifier = Modifier.weight(1f),
            thickness = 0.5.dp,
            color = MaterialTheme.colorScheme.outlineVariant
        )
        Surface(
            shape = CircleShape,
            color = if (cue.isBgm) {
                MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.7f)
            } else {
                MaterialTheme.colorScheme.surfaceContainerLow
            },
            modifier = Modifier.padding(horizontal = 10.dp)
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (cue.isBgm) {
                    Icon(
                        imageVector = Icons.Rounded.MusicNote,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onTertiaryContainer,
                        modifier = Modifier.size(13.dp)
                    )
                    Spacer(Modifier.width(4.dp))
                }
                Text(
                    text = cue.text,
                    style = MaterialTheme.typography.labelSmall,
                    color = if (cue.isBgm) {
                        MaterialTheme.colorScheme.onTertiaryContainer
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    }
                )
            }
        }
        HorizontalDivider(
            modifier = Modifier.weight(1f),
            thickness = 0.5.dp,
            color = MaterialTheme.colorScheme.outlineVariant
        )
    }
}

@Composable
fun DialogueTurnRow(
    turn: WikiBlock.DialogueTurn,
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
    if (turn.isNarrator) {
        Column(
            modifier = modifier
                .fillMaxWidth()
                .padding(vertical = 4.dp, horizontal = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            turn.sceneImage?.let { img ->
                AsyncImage(
                    model = img.thumbnailUrl,
                    contentDescription = img.caption,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .width(200.dp)
                        .height(126.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainerLow)
                        .clickable { onImageClick(img) }
                )
            }
            if (turn.spans.isNotEmpty()) {
                WikiRichText(
                    spans = turn.spans,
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
        }
        return
    }

    val bubbleColor = when (turn.bubbleStyle) {
        DialogueBubbleStyle.NORMAL -> if (turn.isPlayer) {
            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
        } else {
            MaterialTheme.colorScheme.surfaceContainerLow
        }
        DialogueBubbleStyle.SHARP -> if (turn.isPlayer) {
            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.78f)
        } else {
            MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.36f)
        }
        DialogueBubbleStyle.CLOUD -> if (turn.isPlayer) {
            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.34f)
        } else {
            MaterialTheme.colorScheme.surfaceContainerLowest
        }
        DialogueBubbleStyle.CLOUD_GRAY -> MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.72f)
    }

    val bubbleBorder = when (turn.bubbleStyle) {
        DialogueBubbleStyle.NORMAL -> null
        DialogueBubbleStyle.SHARP -> BorderStroke(
            width = 1.5.dp,
            color = if (turn.isPlayer) {
                MaterialTheme.colorScheme.primary.copy(alpha = 0.65f)
            } else {
                MaterialTheme.colorScheme.error.copy(alpha = 0.52f)
            }
        )
        DialogueBubbleStyle.CLOUD -> BorderStroke(
            width = 1.dp,
            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.78f)
        )
        DialogueBubbleStyle.CLOUD_GRAY -> BorderStroke(
            width = 1.dp,
            color = MaterialTheme.colorScheme.outline.copy(alpha = 0.38f)
        )
    }

    val bubbleShape = when (turn.bubbleStyle) {
        DialogueBubbleStyle.SHARP -> RoundedCornerShape(4.dp)
        DialogueBubbleStyle.CLOUD, DialogueBubbleStyle.CLOUD_GRAY -> RoundedCornerShape(24.dp)
        DialogueBubbleStyle.NORMAL -> if (turn.isPlayer) {
            RoundedCornerShape(topStart = 18.dp, topEnd = 4.dp, bottomStart = 18.dp, bottomEnd = 18.dp)
        } else {
            RoundedCornerShape(topStart = 4.dp, topEnd = 18.dp, bottomStart = 18.dp, bottomEnd = 18.dp)
        }
    }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp),
        horizontalArrangement = if (turn.isPlayer) Arrangement.End else Arrangement.Start,
        verticalAlignment = Alignment.Top
    ) {
        if (!turn.isPlayer) {
            DialogueAvatar(
                avatarUrl = turn.avatarUrl,
                fallback = turn.avatarFallback,
                isPlayer = false,
                reversed = turn.avatarReversed,
                onClick = {
                    turn.avatarUrl?.let { url ->
                        onImageClick(GalleryImage(url, url, turn.speaker))
                    }
                }
            )
            Spacer(Modifier.width(10.dp))
        }

        Column(
            modifier = Modifier.weight(1f, fill = false),
            horizontalAlignment = if (turn.isPlayer) Alignment.End else Alignment.Start
        ) {
            if (turn.speaker.isNotBlank() || turn.tag.isNotBlank()) {
                Row(
                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (turn.isPlayer && turn.tag.isNotBlank()) {
                        DialogueTagBadge(tag = turn.tag)
                    }
                    if (turn.speaker.isNotBlank()) {
                        Text(
                            text = turn.speaker,
                            style = MaterialTheme.typography.labelSmall,
                            color = if (turn.isPlayer) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    if (!turn.isPlayer && turn.tag.isNotBlank()) {
                        DialogueTagBadge(tag = turn.tag)
                    }
                }
            }
            if (turn.bubbleStyle == DialogueBubbleStyle.CLOUD || turn.bubbleStyle == DialogueBubbleStyle.CLOUD_GRAY) {
                Row(
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 1.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val dotColor = if (turn.bubbleStyle == DialogueBubbleStyle.CLOUD_GRAY) {
                        MaterialTheme.colorScheme.outline.copy(alpha = 0.48f)
                    } else {
                        MaterialTheme.colorScheme.primary.copy(alpha = 0.42f)
                    }
                    Box(Modifier.size(4.dp).clip(CircleShape).background(dotColor))
                    Box(Modifier.size(6.dp).clip(CircleShape).background(dotColor))
                }
            }
            Surface(
                shape = bubbleShape,
                color = bubbleColor,
                border = bubbleBorder
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 13.dp, vertical = 9.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (turn.spans.isNotEmpty()) {
                        WikiRichText(
                            spans = turn.spans,
                            style = MaterialTheme.typography.bodyMedium,
                            fontScale = fontScale,
                            revealedHeimuIds = revealedHeimuIds,
                            onToggleHeimu = onToggleHeimu,
                            onWikiLinkClick = onWikiLinkClick,
                            onRedLinkClick = onRedLinkClick,
                            onExternalLinkClick = onExternalLinkClick,
                            onFootnoteClick = onFootnoteClick
                        )
                    }
                    turn.sceneImage?.let { img ->
                        AsyncImage(
                            model = img.thumbnailUrl,
                            contentDescription = img.caption,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .width(176.dp)
                                .height(110.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .clickable { onImageClick(img) }
                        )
                    }
                }
            }
        }

        if (turn.isPlayer) {
            Spacer(Modifier.width(10.dp))
            DialogueAvatar(
                avatarUrl = turn.avatarUrl,
                fallback = turn.avatarFallback,
                isPlayer = true,
                reversed = turn.avatarReversed,
                onClick = {
                    turn.avatarUrl?.let { url ->
                        onImageClick(GalleryImage(url, url, turn.speaker))
                    }
                }
            )
        }
    }
}

@Composable
private fun DialogueTagBadge(tag: String) {
    Surface(
        shape = CircleShape,
        color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.72f)
    ) {
        Text(
            text = tag,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSecondaryContainer,
            modifier = Modifier.padding(horizontal = 7.dp, vertical = 1.dp)
        )
    }
}

@Composable
private fun DialogueAvatar(
    avatarUrl: String?,
    fallback: String,
    isPlayer: Boolean,
    reversed: Boolean = false,
    onClick: () -> Unit
) {
    if (!avatarUrl.isNullOrBlank()) {
        AsyncImage(
            model = avatarUrl,
            contentDescription = fallback,
            contentScale = ContentScale.Crop,
            alignment = Alignment.TopCenter,
            modifier = Modifier
                .size(40.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.surfaceContainerLow)
                .graphicsLayer {
                    if (reversed) scaleX = -1f
                }
                .clickable(onClick = onClick)
        )
    } else {
        Box(
            modifier = Modifier
                .size(40.dp)
                .clip(CircleShape)
                .background(
                    if (isPlayer) MaterialTheme.colorScheme.primaryContainer
                    else MaterialTheme.colorScheme.secondaryContainer
                ),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = fallback.ifBlank { "?" }.take(1),
                style = MaterialTheme.typography.labelLarge,
                color = if (isPlayer) MaterialTheme.colorScheme.onPrimaryContainer
                else MaterialTheme.colorScheme.onSecondaryContainer
            )
        }
    }
}
