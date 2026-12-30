package cc.thbwiki.reader.ui.components.templates.thd2

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cc.thbwiki.reader.data.model.GalleryImage
import cc.thbwiki.reader.data.model.Thd2HeroAttribute
import cc.thbwiki.reader.data.model.WikiBlock
import cc.thbwiki.reader.ui.components.expressivePressMotion
import coil.compose.AsyncImage

@Composable
fun Thd2HeroCardView(
    hero: WikiBlock.Thd2HeroCard,
    onImageClick: (GalleryImage) -> Unit,
    modifier: Modifier = Modifier
) {
    val cs = MaterialTheme.colorScheme
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp),
        shape = RoundedCornerShape(24.dp),
        color = cs.surfaceContainerLow,
        border = BorderStroke(1.dp, cs.outlineVariant.copy(alpha = 0.45f))
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Header bar with Hero Name & Primary Attribute badge
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = hero.name,
                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                    color = cs.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                val primaryAttr = hero.attributes.firstOrNull { it.isPrimary }
                if (primaryAttr != null) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = cs.primaryContainer
                    ) {
                        Text(
                            text = "${primaryAttr.label}主属性",
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = cs.onPrimaryContainer,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
                }
            }

            // Portrait Showcase (natively animates GIFs via Coil ImageDecoderDecoder/GifDecoder)
            if (!hero.portraitUrl.isNullOrBlank()) {
                val interaction = remember(hero.portraitUrl) { MutableInteractionSource() }
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(18.dp))
                        .background(cs.surfaceContainer)
                        .expressivePressMotion(interaction)
                        .clickable(
                            interactionSource = interaction,
                            indication = androidx.compose.material3.ripple()
                        ) {
                            onImageClick(
                                GalleryImage(
                                    thumbnailUrl = hero.portraitUrl,
                                    fullUrl = hero.portraitUrl,
                                    caption = hero.name,
                                    widthPx = hero.portraitWidthPx,
                                    heightPx = hero.portraitHeightPx
                                )
                            )
                        }
                        .padding(vertical = 8.dp),
                    contentAlignment = Alignment.Center
                ) {
                    AsyncImage(
                        model = hero.portraitUrl,
                        contentDescription = hero.name,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .widthIn(max = 280.dp)
                            .heightIn(min = 160.dp, max = 300.dp)
                            .clip(RoundedCornerShape(14.dp))
                    )
                }
            }

            // 3-Column STR / AGI / INT Attribute Strip
            if (hero.attributes.isNotEmpty()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    hero.attributes.forEach { attr ->
                        Thd2AttributeChip(
                            attr = attr,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }

            // Level Scaling Matrix (等级 / 基础 / 1 / 16 / 25)
            if (hero.scalingRows.isNotEmpty()) {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    color = cs.surfaceContainer
                ) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        if (hero.scalingHeaders.isNotEmpty()) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(cs.secondaryContainer.copy(alpha = 0.55f))
                                    .padding(horizontal = 10.dp, vertical = 7.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                hero.scalingHeaders.forEachIndexed { idx, header ->
                                    Text(
                                        text = header,
                                        style = MaterialTheme.typography.labelSmall.copy(
                                            fontWeight = FontWeight.Bold,
                                            fontFeatureSettings = "tnum"
                                        ),
                                        color = cs.onSecondaryContainer,
                                        textAlign = if (idx == 0) TextAlign.Start else TextAlign.End,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(if (idx == 0) 1.35f else 1f)
                                    )
                                }
                            }
                        }
                        hero.scalingRows.forEachIndexed { rowIdx, row ->
                            if (rowIdx > 0) {
                                HorizontalDivider(
                                    thickness = 0.5.dp,
                                    color = cs.outlineVariant.copy(alpha = 0.35f)
                                )
                            }
                            val bg = if (rowIdx % 2 == 1) cs.surfaceContainerHigh.copy(alpha = 0.5f) else cs.surfaceContainer
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(bg)
                                    .padding(horizontal = 10.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = row.label,
                                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                    color = cs.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1.35f)
                                )
                                row.values.forEach { value ->
                                    Text(
                                        text = value,
                                        style = MaterialTheme.typography.bodySmall.copy(
                                            fontFeatureSettings = "tnum",
                                            fontSize = 12.sp
                                        ),
                                        color = cs.onSurface,
                                        textAlign = TextAlign.End,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Base Stats 2-Column Compact Grid
            if (hero.baseStats.isNotEmpty()) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    hero.baseStats.chunked(2).forEach { pair ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            pair.forEach { stat ->
                                Surface(
                                    modifier = Modifier.weight(1f),
                                    shape = RoundedCornerShape(12.dp),
                                    color = cs.surfaceContainer
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 10.dp, vertical = 7.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text(
                                            text = stat.label,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = cs.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f)
                                        )
                                        Text(
                                            text = stat.value,
                                            style = MaterialTheme.typography.labelMedium.copy(
                                                fontWeight = FontWeight.SemiBold,
                                                fontFeatureSettings = "tnum"
                                            ),
                                            color = cs.onSurface,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }
                            if (pair.size == 1) {
                                Spacer(modifier = Modifier.weight(1f))
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Thd2AttributeChip(
    attr: Thd2HeroAttribute,
    modifier: Modifier = Modifier
) {
    val cs = MaterialTheme.colorScheme
    val containerColor = if (attr.isPrimary) cs.primaryContainer else cs.surfaceContainer
    val titleColor = if (attr.isPrimary) cs.onPrimaryContainer else cs.onSurface
    val subColor = if (attr.isPrimary) cs.onPrimaryContainer.copy(alpha = 0.8f) else cs.onSurfaceVariant

    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(16.dp),
        color = containerColor,
        border = if (attr.isPrimary) {
            BorderStroke(1.dp, cs.primary.copy(alpha = 0.45f))
        } else {
            null
        }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 9.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            if (!attr.iconUrl.isNullOrBlank()) {
                AsyncImage(
                    model = attr.iconUrl,
                    contentDescription = attr.label,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(30.dp)
                        .clip(CircleShape)
                )
            }
            Text(
                text = attr.label,
                style = MaterialTheme.typography.labelSmall,
                color = subColor,
                maxLines = 1
            )
            Row(
                verticalAlignment = Alignment.Bottom,
                horizontalArrangement = Arrangement.Center
            ) {
                Text(
                    text = attr.baseValue,
                    style = MaterialTheme.typography.titleSmall.copy(
                        fontWeight = FontWeight.Bold,
                        fontFeatureSettings = "tnum"
                    ),
                    color = titleColor
                )
                if (attr.growthValue.isNotBlank()) {
                    Text(
                        text = attr.growthValue,
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontFeatureSettings = "tnum"
                        ),
                        color = subColor,
                        modifier = Modifier.padding(start = 1.dp, bottom = 1.dp)
                    )
                }
            }
        }
    }
}
