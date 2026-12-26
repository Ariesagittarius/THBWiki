package cc.thbwiki.reader.ui.components.templates

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.carousel.HorizontalMultiBrowseCarousel
import androidx.compose.material3.carousel.rememberCarouselState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cc.thbwiki.reader.data.model.GalleryImage
import cc.thbwiki.reader.data.model.WikiBlock
import cc.thbwiki.reader.ui.components.WikiRichText
import cc.thbwiki.reader.ui.components.expressivePressMotion
import coil.compose.AsyncImage

/**
 * Material 3 Expressive Bilingual Spell Card / Section Header Bar (`.jah1` | `.zhh1`).
 */
@Composable
fun BilingualBannerBar(
    banner: WikiBlock.BilingualBanner,
    fontScale: Float,
    revealedHeimuIds: Set<String>,
    onToggleHeimu: (String) -> Unit,
    onWikiLinkClick: (String) -> Unit,
    onRedLinkClick: (String) -> Unit,
    onExternalLinkClick: (String) -> Unit,
    onFootnoteClick: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = MaterialTheme.shapes.small,
        color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.48f),
        border = BorderStroke(0.75.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)),
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp)
    ) {
        val hasBoth = banner.jaSpans.isNotEmpty() && banner.zhSpans.isNotEmpty()
        val dividerColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .then(
                    if (hasBoth) {
                        Modifier.drawBehind {
                            val vPad = 10.dp.toPx()
                            val contentH = (size.height - vPad * 2f).coerceAtLeast(0f)
                            val lineH = contentH * 0.85f
                            val topY = vPad + (contentH - lineH) * 0.5f
                            val x = size.width * 0.5f
                            drawLine(
                                color = dividerColor,
                                start = Offset(x, topY),
                                end = Offset(x, topY + lineH),
                                strokeWidth = 1.dp.toPx()
                            )
                        }
                    } else {
                        Modifier
                    }
                )
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (banner.jaSpans.isNotEmpty()) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .padding(end = if (hasBoth) 10.5.dp else 0.dp)
                ) {
                    WikiRichText(
                        spans = banner.jaSpans,
                        style = MaterialTheme.typography.titleSmall.copy(
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSecondaryContainer
                        ),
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
            if (banner.zhSpans.isNotEmpty()) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .padding(start = if (hasBoth) 10.5.dp else 0.dp)
                ) {
                    WikiRichText(
                        spans = banner.zhSpans,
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
                }
            }
        }
    }
}

/**
 * Material 3 Expressive Media Showcase Card for Spell Card screenshots + integrated commentary
 * (e.g. `东方萃梦想/雾雨魔理沙` -> `符卡信息`).
 */
@Composable
fun MediaShowcaseCard(
    showcase: WikiBlock.MediaShowcase,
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
    Surface(
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
        border = BorderStroke(0.75.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.52f)),
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp)
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            // Media stage
            when (showcase.images.size) {
                0 -> Unit
                1 -> {
                    val img = showcase.images.first()
                    val interaction = remember(img.thumbnailUrl) { MutableInteractionSource() }
                    cc.thbwiki.reader.ui.components.RatedImageGate(
                        imageKey = img.thumbnailUrl,
                        rating = img.contentRating,
                        shape = MaterialTheme.shapes.small,
                        minHeight = 148.dp,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        AsyncImage(
                            model = img.thumbnailUrl,
                            contentDescription = img.caption,
                            contentScale = ContentScale.Fit,
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 140.dp, max = 260.dp)
                                .expressivePressMotion(interaction, pressedScale = 0.985f)
                                .background(MaterialTheme.colorScheme.surfaceContainerLow)
                                .clickable(
                                    interactionSource = interaction,
                                    indication = androidx.compose.material3.ripple()
                                ) { onImageClick(img) }
                        )
                    }
                }
                2 -> {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(MaterialTheme.colorScheme.surfaceContainerLow)
                            .padding(10.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        showcase.images.forEach { img ->
                            val interaction = remember(img.thumbnailUrl) { MutableInteractionSource() }
                            cc.thbwiki.reader.ui.components.RatedImageGate(
                                imageKey = img.thumbnailUrl,
                                rating = img.contentRating,
                                shape = MaterialTheme.shapes.small,
                                minHeight = 172.dp,
                                compact = true,
                                modifier = Modifier
                                    .weight(1f)
                                    .height(172.dp)
                            ) {
                                AsyncImage(
                                    model = img.thumbnailUrl,
                                    contentDescription = img.caption,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .expressivePressMotion(interaction)
                                        .clip(MaterialTheme.shapes.small)
                                        .clickable(
                                            interactionSource = interaction,
                                            indication = androidx.compose.material3.ripple()
                                        ) { onImageClick(img) }
                                )
                            }
                        }
                    }
                }
                else -> {
                    val carouselState = rememberCarouselState { showcase.images.size }
                    HorizontalMultiBrowseCarousel(
                        state = carouselState,
                        preferredItemWidth = 220.dp,
                        itemSpacing = 10.dp,
                        contentPadding = PaddingValues(10.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(204.dp)
                            .background(MaterialTheme.colorScheme.surfaceContainerLow)
                    ) { index ->
                        val img = showcase.images[index]
                        val interaction = remember(img.thumbnailUrl) { MutableInteractionSource() }
                        cc.thbwiki.reader.ui.components.RatedImageGate(
                            imageKey = img.thumbnailUrl,
                            rating = img.contentRating,
                            shape = MaterialTheme.shapes.medium,
                            minHeight = 180.dp,
                            compact = true,
                            modifier = Modifier
                                .fillMaxSize()
                                .maskClip(MaterialTheme.shapes.medium)
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .expressivePressMotion(interaction, pressedScale = 0.98f)
                                    .clickable(
                                        interactionSource = interaction,
                                        indication = androidx.compose.material3.ripple()
                                    ) { onImageClick(img) }
                            ) {
                                AsyncImage(
                                    model = img.thumbnailUrl,
                                    contentDescription = img.caption,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize()
                                )
                            }
                        }
                    }
                }
            }

            // Caption + integrated commentary block
            if (showcase.captionSpans.isNotEmpty() || showcase.descriptionSpans.isNotEmpty()) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (showcase.captionSpans.isNotEmpty()) {
                        WikiRichText(
                            spans = showcase.captionSpans,
                            style = MaterialTheme.typography.labelLarge.copy(
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.primary
                            ),
                            fontScale = fontScale,
                            revealedHeimuIds = revealedHeimuIds,
                            onToggleHeimu = onToggleHeimu,
                            onWikiLinkClick = onWikiLinkClick,
                            onRedLinkClick = onRedLinkClick,
                            onExternalLinkClick = onExternalLinkClick,
                            onFootnoteClick = onFootnoteClick
                        )
                    }
                    if (showcase.captionSpans.isNotEmpty() && showcase.descriptionSpans.isNotEmpty()) {
                        HorizontalDivider(
                            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f),
                            thickness = 0.5.dp
                        )
                    }
                    if (showcase.descriptionSpans.isNotEmpty()) {
                        WikiRichText(
                            spans = showcase.descriptionSpans,
                            style = MaterialTheme.typography.bodyMedium.copy(
                                color = MaterialTheme.colorScheme.onSurface,
                                lineHeight = (22f * fontScale).sp
                            ),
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
}
