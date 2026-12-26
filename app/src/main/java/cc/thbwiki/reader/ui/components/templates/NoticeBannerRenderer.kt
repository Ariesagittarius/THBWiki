package cc.thbwiki.reader.ui.components.templates

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.AutoStories
import androidx.compose.material.icons.rounded.Construction
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.SportsEsports
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import cc.thbwiki.reader.data.model.WikiBlock
import cc.thbwiki.reader.ui.components.WikiRichText
import coil.compose.AsyncImage

/**
 * Material 3 Expressive Wiki Notice Banner — honors THBWiki's left-accented editorial notice cards
 * (`page-content-header`, `ambox-notice`, AI disclaimer, construction banner) with tonal surface,
 * left accent bar, icon/illustration medallion, and clickable rich-text spans.
 */
@Composable
fun WikiNoticeBannerCard(
    callout: WikiBlock.Callout,
    fontScale: Float,
    revealedHeimuIds: Set<String>,
    onToggleHeimu: (String) -> Unit,
    onWikiLinkClick: (String) -> Unit,
    onRedLinkClick: (String) -> Unit,
    onExternalLinkClick: (String) -> Unit,
    onFootnoteClick: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val containerColor = when (callout.tone) {
        "danger" -> MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.65f)
        "ai", "warning" -> MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.58f)
        "construction" -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.48f)
        else -> MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.50f)
    }
    val accentColor = when (callout.tone) {
        "danger" -> MaterialTheme.colorScheme.error
        "ai", "warning" -> MaterialTheme.colorScheme.tertiary
        "construction" -> MaterialTheme.colorScheme.primary
        else -> MaterialTheme.colorScheme.secondary
    }
    val iconVector = when (callout.tone) {
        "danger" -> Icons.Rounded.WarningAmber
        "music" -> Icons.Rounded.MusicNote
        "game" -> Icons.Rounded.SportsEsports
        "book" -> Icons.Rounded.AutoStories
        "ai" -> Icons.Rounded.AutoAwesome
        "construction" -> Icons.Rounded.Construction
        "warning" -> Icons.Rounded.WarningAmber
        else -> Icons.Rounded.Info
    }

    Surface(
        shape = RoundedCornerShape(22.dp),
        color = containerColor,
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .drawBehind {
                    val barX = 10.dp.toPx()
                    val vPad = 13.dp.toPx()
                    val barW = 4.5.dp.toPx()
                    val barH = (size.height - vPad * 2f).coerceAtLeast(0f)
                    if (barH > 0f) {
                        val radius = barW / 2f
                        drawRoundRect(
                            color = accentColor,
                            topLeft = Offset(barX, vPad),
                            size = Size(barW, barH),
                            cornerRadius = CornerRadius(radius, radius)
                        )
                    }
                }
                .padding(start = 26.5.dp, end = 16.dp, top = 13.dp, bottom = 13.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.92f),
                modifier = Modifier.size(40.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    if (!callout.iconUrl.isNullOrBlank()) {
                        AsyncImage(
                            model = callout.iconUrl,
                            contentDescription = callout.title,
                            contentScale = ContentScale.Fit,
                            modifier = Modifier
                                .size(28.dp)
                                .clip(CircleShape)
                        )
                    } else {
                        Icon(
                            imageVector = iconVector,
                            contentDescription = null,
                            tint = accentColor,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                if (callout.title.isNotBlank()) {
                    Text(
                        text = callout.title,
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.ExtraBold),
                        color = accentColor
                    )
                }
                if (callout.spans.isNotEmpty()) {
                    WikiRichText(
                        spans = callout.spans,
                        style = MaterialTheme.typography.bodyMedium,
                        fontScale = fontScale * 0.95f,
                        revealedHeimuIds = revealedHeimuIds,
                        onToggleHeimu = onToggleHeimu,
                        onWikiLinkClick = onWikiLinkClick,
                        onRedLinkClick = onRedLinkClick,
                        onExternalLinkClick = onExternalLinkClick,
                        onFootnoteClick = onFootnoteClick
                    )
                } else {
                    Text(
                        text = callout.text,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
            }
        }
    }
}
