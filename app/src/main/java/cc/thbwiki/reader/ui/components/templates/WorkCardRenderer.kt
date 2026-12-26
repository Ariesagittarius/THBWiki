package cc.thbwiki.reader.ui.components.templates

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import cc.thbwiki.reader.data.model.WikiBlock
import cc.thbwiki.reader.ui.components.RatedImageGate
import cc.thbwiki.reader.ui.components.WikiRichText
import cc.thbwiki.reader.ui.components.expressivePressMotion
import coil.compose.AsyncImage

/**
 * Compact horizontal work card for THBWiki `<div class="simple_work">` (doujinshi, albums, games).
 * Applies MD3E tactile press scale only when the card carries a valid wiki navigation target.
 */
@Composable
fun WorkMediaRowCard(
    work: WikiBlock.WorkCard,
    fontScale: Float,
    revealedHeimuIds: Set<String>,
    onToggleHeimu: (String) -> Unit,
    onWikiLinkClick: (String) -> Unit,
    onRedLinkClick: (String) -> Unit,
    onExternalLinkClick: (String) -> Unit,
    onFootnoteClick: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val isNavigable = !work.targetPage.isNullOrBlank()
    val interactionSource = remember(work.title, work.targetPage) { MutableInteractionSource() }

    Surface(
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
        border = BorderStroke(0.75.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)),
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 3.dp)
            .then(
                if (isNavigable) {
                    Modifier
                        .expressivePressMotion(interactionSource)
                        .clip(MaterialTheme.shapes.medium)
                        .clickable(
                            interactionSource = interactionSource,
                            indication = androidx.compose.material3.ripple()
                        ) {
                            val target = work.targetPage ?: return@clickable
                            if (work.isRedLink) onRedLinkClick(target) else onWikiLinkClick(target)
                        }
                } else {
                    Modifier
                }
            )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            verticalAlignment = Alignment.Top
        ) {
            if (!work.coverUrl.isNullOrBlank()) {
                RatedImageGate(
                    imageKey = work.coverUrl,
                    rating = work.coverContentRating,
                    shape = MaterialTheme.shapes.small,
                    minHeight = 0.dp,
                    compact = true,
                    modifier = Modifier
                        .width(74.dp)
                        .height(104.dp)
                ) {
                    AsyncImage(
                        model = work.coverUrl,
                        contentDescription = work.title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .fillMaxSize()
                            .clip(MaterialTheme.shapes.small)
                            .background(MaterialTheme.colorScheme.surfaceContainerLow)
                    )
                }
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Text(
                    text = work.title,
                    style = MaterialTheme.typography.titleMedium.copy(
                        fontWeight = FontWeight.ExtraBold
                    ),
                    color = if (work.isRedLink) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                work.propLines.forEach { spans ->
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
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }
    }
}
