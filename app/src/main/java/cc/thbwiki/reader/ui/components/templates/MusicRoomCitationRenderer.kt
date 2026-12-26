package cc.thbwiki.reader.ui.components.templates

import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cc.thbwiki.reader.data.model.WikiBlock
import cc.thbwiki.reader.ui.components.InlineAudioPlayerBar
import cc.thbwiki.reader.ui.components.wikiCollapseTransition
import cc.thbwiki.reader.ui.components.wikiExpandTransition
import cc.thbwiki.reader.ui.theme.LocalThbReduceMotion

/**
 * Material 3 Expressive editorial Music Room citation card for THBWiki `模板:音乐室引用`
 * (`<div class="musicroom-citation">`).
 */
@Composable
fun MusicRoomCitationCard(
    citation: WikiBlock.MusicRoomCitation,
    fontScale: Float,
    onWikiLinkClick: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    var showOriginal by rememberSaveable(citation.titleZh, citation.titleJa) { mutableStateOf(false) }
    val reduceMotion = LocalThbReduceMotion.current
    val chevronRotation by animateFloatAsState(
        targetValue = if (showOriginal) 180f else 0f,
        animationSpec = if (reduceMotion) snap() else MaterialTheme.motionScheme.fastSpatialSpec(),
        label = "musicCitationChevron"
    )

    Surface(
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
        border = BorderStroke(0.75.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)),
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Header with MD3E organic cookie music emblem, category, track title, and composer
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.Top,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Surface(
                    shape = MaterialShapes.Cookie6Sided.toShape(),
                    color = MaterialTheme.colorScheme.tertiaryContainer,
                    modifier = Modifier.size(38.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Rounded.MusicNote,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onTertiaryContainer,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    if (citation.category.isNotBlank()) {
                        Text(
                            text = citation.category,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    val primaryTitle = citation.titleZh.ifBlank { citation.titleJa }
                    if (primaryTitle.isNotBlank()) {
                        Text(
                            text = primaryTitle,
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                            color = if (!citation.titleTargetPage.isNullOrBlank()) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.onSurface
                            },
                            modifier = if (!citation.titleTargetPage.isNullOrBlank()) {
                                Modifier.clickable { onWikiLinkClick(citation.titleTargetPage) }
                            } else Modifier
                        )
                    }
                    if (citation.titleJa.isNotBlank() && citation.titleJa != primaryTitle) {
                        Text(
                            text = citation.titleJa,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.82f)
                        )
                    }
                }
                if (citation.composer.isNotBlank()) {
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.72f)
                    ) {
                        Text(
                            text = "♪ ${citation.composer}",
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
                        )
                    }
                }
            }

            if (!citation.audioUrl.isNullOrBlank()) {
                InlineAudioPlayerBar(
                    track = WikiBlock.AudioTrack(
                        title = citation.titleZh.ifBlank { citation.titleJa },
                        subtitle = citation.composer,
                        fileName = citation.audioFileName,
                        audioUrl = citation.audioUrl
                    )
                )
            }

            val hasZh = citation.commentZh.isNotBlank()
            val hasJa = citation.commentJa.isNotBlank()
            if (hasZh || hasJa) {
                val railColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.55f)
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .drawBehind {
                            val barW = 3.dp.toPx()
                            val radius = barW / 2f
                            drawRoundRect(
                                color = railColor,
                                topLeft = Offset.Zero,
                                size = Size(barW, size.height),
                                cornerRadius = CornerRadius(radius, radius)
                            )
                        }
                        .padding(start = 13.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                        if (hasZh) {
                            Text(
                                text = citation.commentZh,
                                style = MaterialTheme.typography.bodyMedium.copy(
                                    fontSize = (14.5f * fontScale).sp,
                                    lineHeight = (23f * fontScale).sp
                                ),
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                        if (hasJa) {
                            AnimatedVisibility(
                                visible = !hasZh || showOriginal,
                                enter = wikiExpandTransition(),
                                exit = wikiCollapseTransition()
                            ) {
                                Text(
                                    text = citation.commentJa,
                                    style = MaterialTheme.typography.bodySmall.copy(
                                        fontSize = (13f * fontScale).sp,
                                        lineHeight = (20f * fontScale).sp
                                    ),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        if (hasZh && hasJa) {
                            Surface(
                                shape = CircleShape,
                                color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.52f),
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .clickable(role = Role.Button) { showOriginal = !showOriginal }
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(3.dp)
                                ) {
                                    Text(
                                        text = if (showOriginal) "收起日文原文" else "查看日文原文",
                                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                        color = MaterialTheme.colorScheme.onSecondaryContainer
                                    )
                                    Icon(
                                        imageVector = Icons.Rounded.ExpandMore,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                        modifier = Modifier
                                            .size(14.dp)
                                            .rotate(chevronRotation)
                                    )
                                }
                            }
                        }
                }
            }
        }
    }
}
