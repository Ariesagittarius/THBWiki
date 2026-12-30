package cc.thbwiki.reader.ui.components.templates.thd2

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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
import cc.thbwiki.reader.ui.components.WikiRichText
import coil.compose.AsyncImage

@Composable
fun Thd2TalentTreeCard(
    tree: WikiBlock.Thd2TalentTree,
    fontScale: Float,
    revealedHeimuIds: Set<String>,
    onToggleHeimu: (String) -> Unit,
    onWikiLinkClick: (String) -> Unit,
    onRedLinkClick: (String) -> Unit,
    onExternalLinkClick: (String) -> Unit,
    onFootnoteClick: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val cs = MaterialTheme.colorScheme
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp),
        shape = RoundedCornerShape(22.dp),
        color = cs.surfaceContainerLow,
        border = BorderStroke(1.dp, cs.outlineVariant.copy(alpha = 0.45f))
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = tree.title,
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                color = cs.onSurface,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth()
            )

            tree.tiers.forEachIndexed { idx, tier ->
                val levelBg = when (idx) {
                    0 -> cs.primary
                    1 -> cs.primary.copy(alpha = 0.85f)
                    2 -> cs.secondary
                    else -> cs.secondaryContainer
                }
                val levelFg = when (idx) {
                    0, 1 -> cs.onPrimary
                    2 -> cs.onSecondary
                    else -> cs.onSecondaryContainer
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Surface(
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(14.dp),
                        color = cs.surfaceContainer
                    ) {
                        WikiRichText(
                            spans = tier.leftSpans,
                            style = MaterialTheme.typography.bodySmall.copy(textAlign = TextAlign.Center),
                            fontScale = fontScale,
                            revealedHeimuIds = revealedHeimuIds,
                            onToggleHeimu = onToggleHeimu,
                            onWikiLinkClick = onWikiLinkClick,
                            onRedLinkClick = onRedLinkClick,
                            onExternalLinkClick = onExternalLinkClick,
                            onFootnoteClick = onFootnoteClick,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 8.dp, vertical = 10.dp)
                        )
                    }

                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .clip(CircleShape)
                            .background(levelBg),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = tier.level,
                            style = MaterialTheme.typography.labelLarge.copy(
                                fontWeight = FontWeight.Bold,
                                fontFeatureSettings = "tnum"
                            ),
                            color = levelFg
                        )
                    }

                    Surface(
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(14.dp),
                        color = cs.surfaceContainer
                    ) {
                        WikiRichText(
                            spans = tier.rightSpans,
                            style = MaterialTheme.typography.bodySmall.copy(textAlign = TextAlign.Center),
                            fontScale = fontScale,
                            revealedHeimuIds = revealedHeimuIds,
                            onToggleHeimu = onToggleHeimu,
                            onWikiLinkClick = onWikiLinkClick,
                            onRedLinkClick = onRedLinkClick,
                            onExternalLinkClick = onExternalLinkClick,
                            onFootnoteClick = onFootnoteClick,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 8.dp, vertical = 10.dp)
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun Thd2SkillBuildCard(
    build: WikiBlock.Thd2SkillBuild,
    onImageClick: (GalleryImage) -> Unit,
    modifier: Modifier = Modifier
) {
    val cs = MaterialTheme.colorScheme
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp),
        shape = RoundedCornerShape(20.dp),
        color = cs.surfaceContainerLow,
        border = BorderStroke(1.dp, cs.outlineVariant.copy(alpha = 0.45f))
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            build.rows.forEachIndexed { idx, row ->
                if (idx > 0) {
                    HorizontalDivider(
                        thickness = 0.5.dp,
                        color = cs.outlineVariant.copy(alpha = 0.35f)
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    AsyncImage(
                        model = row.iconUrl,
                        contentDescription = row.skillLabel,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .size(40.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(cs.surfaceContainer)
                            .clickable {
                                onImageClick(
                                    GalleryImage(
                                        thumbnailUrl = row.iconUrl,
                                        fullUrl = row.iconUrl,
                                        caption = row.skillLabel
                                    )
                                )
                            }
                    )
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Text(
                            text = row.skillLabel,
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = cs.onSurfaceVariant
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            row.levels.forEach { lv ->
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = cs.primaryContainer
                                ) {
                                    Text(
                                        text = "Lv.$lv",
                                        style = MaterialTheme.typography.labelSmall.copy(
                                            fontWeight = FontWeight.Bold,
                                            fontFeatureSettings = "tnum"
                                        ),
                                        color = cs.onPrimaryContainer,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ItemIconStripView(
    strip: WikiBlock.ItemIconStrip,
    onWikiLinkClick: (String) -> Unit,
    onImageClick: (GalleryImage) -> Unit,
    modifier: Modifier = Modifier
) {
    val cs = MaterialTheme.colorScheme
    FlowRow(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        strip.items.forEach { item ->
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = cs.surfaceContainerLow,
                border = BorderStroke(1.dp, cs.outlineVariant.copy(alpha = 0.4f)),
                modifier = Modifier
                    .width(74.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .clickable {
                        val target = item.targetPage
                        if (!target.isNullOrBlank()) {
                            onWikiLinkClick(target)
                        } else {
                            onImageClick(
                                GalleryImage(
                                    thumbnailUrl = item.iconUrl,
                                    fullUrl = item.fullImageUrl,
                                    caption = item.name
                                )
                            )
                        }
                    }
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 7.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    AsyncImage(
                        model = item.iconUrl,
                        contentDescription = item.name,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .size(width = 56.dp, height = 42.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(cs.surfaceContainer)
                    )
                    if (item.name.isNotBlank()) {
                        Text(
                            text = item.name,
                            style = MaterialTheme.typography.labelSmall,
                            color = cs.onSurface,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            textAlign = TextAlign.Center
                        )
                    }
                }
            }
        }
    }
}
