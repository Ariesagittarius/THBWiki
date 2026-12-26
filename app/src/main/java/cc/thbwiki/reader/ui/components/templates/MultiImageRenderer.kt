package cc.thbwiki.reader.ui.components.templates

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.carousel.HorizontalUncontainedCarousel
import androidx.compose.material3.carousel.rememberCarouselState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import cc.thbwiki.reader.data.model.GalleryImage
import cc.thbwiki.reader.data.model.WikiBlock
import cc.thbwiki.reader.ui.components.expressivePressMotion
import coil.compose.AsyncImage

/**
 * Material 3 Expressive side-by-side showcase for THBWiki `模板:并列图像` (`<div class="multi-image">`).
 * Renders 1-3 images in a balanced exhibition mat, or 4+ images in an official M3
 * [HorizontalUncontainedCarousel] preserving tall character proportions cleanly.
 */
@Composable
fun MultiImageShowcaseCard(
    row: WikiBlock.MultiImageRow,
    onImageClick: (GalleryImage) -> Unit,
    modifier: Modifier = Modifier
) {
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
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (row.header.isNotBlank()) {
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.72f)
                ) {
                    Text(
                        text = row.header,
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp)
                    )
                }
            }

            if (row.items.size <= 3) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.Top
                ) {
                    row.items.forEach { img ->
                        val itemInteraction = remember(img.thumbnailUrl) { MutableInteractionSource() }
                        val masked = cc.thbwiki.reader.ui.components.shouldMaskRatedImage(img.thumbnailUrl, img.contentRating)
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .expressivePressMotion(itemInteraction)
                                .clip(MaterialTheme.shapes.small)
                                .then(
                                    if (masked) Modifier else Modifier.clickable(
                                        interactionSource = itemInteraction,
                                        indication = androidx.compose.material3.ripple()
                                    ) { onImageClick(img) }
                                ),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            cc.thbwiki.reader.ui.components.RatedImageGate(
                                imageKey = img.thumbnailUrl,
                                rating = img.contentRating,
                                shape = MaterialTheme.shapes.small,
                                minHeight = 128.dp,
                                compact = row.items.size > 1,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .aspectRatio(if (row.items.size == 1) 1.35f else 0.88f)
                            ) {
                                AsyncImage(
                                    model = img.thumbnailUrl,
                                    contentDescription = img.caption,
                                    contentScale = ContentScale.Fit,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .aspectRatio(if (row.items.size == 1) 1.35f else 0.88f)
                                        .clip(MaterialTheme.shapes.small)
                                        .background(MaterialTheme.colorScheme.surfaceContainerLow)
                                        .padding(4.dp)
                                )
                            }
                            if (img.caption.isNotBlank()) {
                                Text(
                                    text = img.caption,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    textAlign = TextAlign.Center,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.padding(horizontal = 2.dp)
                                )
                            }
                        }
                    }
                }
            } else {
                val carouselState = rememberCarouselState { row.items.size }
                HorizontalUncontainedCarousel(
                    state = carouselState,
                    itemWidth = 170.dp,
                    itemSpacing = 10.dp,
                    contentPadding = PaddingValues(horizontal = 2.dp),
                    modifier = Modifier.fillMaxWidth()
                ) { index ->
                    val img = row.items[index]
                    val itemInteraction = remember(img.thumbnailUrl) { MutableInteractionSource() }
                    val masked = cc.thbwiki.reader.ui.components.shouldMaskRatedImage(img.thumbnailUrl, img.contentRating)
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .expressivePressMotion(itemInteraction)
                            .maskClip(MaterialTheme.shapes.medium)
                            .then(
                                if (masked) Modifier else Modifier.clickable(
                                    interactionSource = itemInteraction,
                                    indication = androidx.compose.material3.ripple()
                                ) { onImageClick(img) }
                            ),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        cc.thbwiki.reader.ui.components.RatedImageGate(
                            imageKey = img.thumbnailUrl,
                            rating = img.contentRating,
                            shape = MaterialTheme.shapes.medium,
                            minHeight = 176.dp,
                            compact = true,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(176.dp)
                        ) {
                            AsyncImage(
                                model = img.thumbnailUrl,
                                contentDescription = img.caption,
                                contentScale = ContentScale.Fit,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(176.dp)
                                    .clip(MaterialTheme.shapes.medium)
                                    .background(MaterialTheme.colorScheme.surfaceContainerLow)
                                    .padding(5.dp)
                            )
                        }
                        if (img.caption.isNotBlank()) {
                            Text(
                                text = img.caption,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(horizontal = 4.dp)
                            )
                        }
                    }
                }
            }

            if (row.footer.isNotBlank()) {
                Text(
                    text = row.footer,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(horizontal = 6.dp)
                )
            }
        }
    }
}
