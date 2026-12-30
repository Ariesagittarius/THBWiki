package cc.thbwiki.reader.ui.components.templates.thd2

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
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
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import cc.thbwiki.reader.data.model.GalleryImage
import cc.thbwiki.reader.data.model.Thd2SkillType
import cc.thbwiki.reader.data.model.WikiBlock
import cc.thbwiki.reader.ui.components.WikiRichText
import coil.compose.AsyncImage

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun Thd2SkillCardView(
    skill: WikiBlock.Thd2SkillCard,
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
    val cs = MaterialTheme.colorScheme
    val (badgeBg, badgeFg) = when (skill.skillType) {
        Thd2SkillType.INNATE -> cs.secondaryContainer to cs.onSecondaryContainer
        Thd2SkillType.ULTIMATE -> cs.tertiaryContainer to cs.onTertiaryContainer
        Thd2SkillType.NORMAL -> cs.primaryContainer to cs.onPrimaryContainer
    }

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 5.dp),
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
            // Top Row: Skill Icon + Name + Hotkey Pill + Meta Tags
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.Top
            ) {
                if (!skill.iconUrl.isNullOrBlank()) {
                    AsyncImage(
                        model = skill.iconUrl,
                        contentDescription = skill.name,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .size(56.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(cs.surfaceContainer)
                            .clickable {
                                onImageClick(
                                    GalleryImage(
                                        thumbnailUrl = skill.iconUrl,
                                        fullUrl = skill.iconUrl,
                                        caption = skill.name
                                    )
                                )
                            }
                    )
                }

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = skill.name,
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                            color = cs.onSurface,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        if (skill.hotkey.isNotBlank()) {
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = badgeBg
                            ) {
                                Text(
                                    text = skill.hotkey,
                                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                    color = badgeFg,
                                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
                                )
                            }
                        }
                    }

                    if (skill.meta.isNotEmpty()) {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            skill.meta.forEach { m ->
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = cs.surfaceContainerHigh
                                ) {
                                    Text(
                                        text = "${m.label} ${m.value}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = cs.onSurfaceVariant,
                                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Skill Description
            if (skill.descriptionSpans.isNotEmpty()) {
                WikiRichText(
                    spans = skill.descriptionSpans,
                    style = MaterialTheme.typography.bodyMedium,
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

            // Skill Parameters
            if (skill.parameters.isNotEmpty()) {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp),
                    color = cs.surfaceContainer
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        skill.parameters.forEach { param ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.Top
                            ) {
                                if (param.label.isNotBlank()) {
                                    Text(
                                        text = param.label,
                                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Medium),
                                        color = cs.onSurfaceVariant,
                                        modifier = Modifier.padding(end = 10.dp)
                                    )
                                }
                                WikiRichText(
                                    spans = param.valueSpans,
                                    style = MaterialTheme.typography.labelMedium.copy(
                                        fontWeight = FontWeight.SemiBold,
                                        color = cs.primary,
                                        fontFeatureSettings = "tnum"
                                    ),
                                    fontScale = fontScale,
                                    revealedHeimuIds = revealedHeimuIds,
                                    onToggleHeimu = onToggleHeimu,
                                    onWikiLinkClick = onWikiLinkClick,
                                    onRedLinkClick = onRedLinkClick,
                                    onExternalLinkClick = onExternalLinkClick,
                                    onFootnoteClick = onFootnoteClick,
                                    modifier = Modifier.weight(1f, fill = false)
                                )
                            }
                        }
                    }
                }
            }

            // Metrics Row (Cooldown / Cast Range / Mana Cost)
            if (skill.metrics.isNotEmpty()) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    skill.metrics.forEach { metric ->
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = cs.surfaceContainerHigh
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                if (!metric.iconUrl.isNullOrBlank()) {
                                    AsyncImage(
                                        model = metric.iconUrl,
                                        contentDescription = metric.label,
                                        modifier = Modifier
                                            .size(16.dp)
                                            .clip(RoundedCornerShape(4.dp))
                                    )
                                }
                                Text(
                                    text = "${metric.label} ${metric.value}",
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontWeight = FontWeight.SemiBold,
                                        fontFeatureSettings = "tnum"
                                    ),
                                    color = cs.onSurface
                                )
                            }
                        }
                    }
                }
            }

            // Optional Notes / Upgrade Callout
            if (skill.notesSpans.isNotEmpty()) {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                    color = cs.secondaryContainer.copy(alpha = 0.45f)
                ) {
                    WikiRichText(
                        spans = skill.notesSpans,
                        style = MaterialTheme.typography.bodySmall.copy(color = cs.onSecondaryContainer),
                        fontScale = fontScale,
                        revealedHeimuIds = revealedHeimuIds,
                        onToggleHeimu = onToggleHeimu,
                        onWikiLinkClick = onWikiLinkClick,
                        onRedLinkClick = onRedLinkClick,
                        onExternalLinkClick = onExternalLinkClick,
                        onFootnoteClick = onFootnoteClick,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 10.dp, vertical = 8.dp)
                    )
                }
            }

            // Flavor Quote
            if (skill.flavorText.isNotBlank()) {
                HorizontalDivider(
                    thickness = 0.5.dp,
                    color = cs.outlineVariant.copy(alpha = 0.4f)
                )
                Text(
                    text = skill.flavorText,
                    style = MaterialTheme.typography.bodySmall.copy(fontStyle = FontStyle.Italic),
                    color = cs.onSurfaceVariant,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }
}
