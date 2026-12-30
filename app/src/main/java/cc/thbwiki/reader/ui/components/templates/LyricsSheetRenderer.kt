package cc.thbwiki.reader.ui.components.templates

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.snap
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cc.thbwiki.reader.data.model.WikiBlock
import cc.thbwiki.reader.ui.components.WikiConnectedModeGroup
import cc.thbwiki.reader.ui.components.WikiRichText
import cc.thbwiki.reader.ui.components.wikiCollapseHorizontallyTransition
import cc.thbwiki.reader.ui.components.wikiExpandHorizontallyTransition
import cc.thbwiki.reader.ui.theme.LocalThbReduceMotion
import cc.thbwiki.reader.ui.theme.ThbCodeFontFamily

/**
 * Material 3 Expressive editorial lyrics booklet for THBWiki `模板:歌词信息`
 * (`table.tt-type-lyrics`). Features [WikiConnectedModeGroup] language switching,
 * an official [FilterChip] timestamp toggle with horizontal slide transition, and
 * spring-driven content sizing.
 */
@Composable
fun LyricsSheetCard(
    sheet: WikiBlock.LyricsSheet,
    fontScale: Float,
    revealedHeimuIds: Set<String>,
    onToggleHeimu: (String) -> Unit,
    onWikiLinkClick: (String) -> Unit,
    onRedLinkClick: (String) -> Unit,
    onExternalLinkClick: (String) -> Unit,
    onFootnoteClick: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    var mode by rememberSaveable(sheet.title, sheet.lines.size, sheet.hasTranslation) {
        mutableIntStateOf(if (sheet.hasTranslation) 0 else 1)
    } // 0=原译对照, 1=仅原文, 2=仅译文
    var showTime by rememberSaveable(sheet.title) { mutableStateOf(true) }
    val reduceMotion = LocalThbReduceMotion.current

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
                .padding(horizontal = 16.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Header row: lyrics badge + title + official FilterChip timecode toggle
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.primaryContainer
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.MusicNote,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.size(14.dp)
                            )
                            Text(
                                text = "歌词",
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                color = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                        }
                    }
                    if (sheet.title.isNotBlank()) {
                        Text(
                            text = sheet.title,
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1
                        )
                    }
                }

                if (sheet.hasTimeCodes) {
                    FilterChip(
                        selected = showTime,
                        onClick = { showTime = !showTime },
                        label = {
                            Text(
                                text = "时间轴",
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold)
                            )
                        },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Rounded.Schedule,
                                contentDescription = null,
                                modifier = Modifier.size(FilterChipDefaults.IconSize)
                            )
                        }
                    )
                }
            }

            if (sheet.hasTranslation) {
                WikiConnectedModeGroup(
                    options = listOf("原译对照", "仅原文", "仅译文"),
                    selectedIndex = mode,
                    onSelect = { mode = it },
                    fillWidth = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }

            // Airy stanza-grouped lyrics lines with smooth M3E size transitions
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .animateContentSize(
                        animationSpec = if (reduceMotion) snap() else MaterialTheme.motionScheme.defaultSpatialSpec()
                    ),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                sheet.lines.forEach { line ->
                    if (line.isSeparator) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center
                        ) {
                            HorizontalDivider(
                                modifier = Modifier.weight(1f),
                                thickness = 0.5.dp,
                                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)
                            )
                            Text(
                                text = " ✦ ",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary.copy(alpha = 0.55f),
                                modifier = Modifier.padding(horizontal = 8.dp)
                            )
                            HorizontalDivider(
                                modifier = Modifier.weight(1f),
                                thickness = 0.5.dp,
                                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)
                            )
                        }
                    } else if (line.isSectionHeader) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(MaterialTheme.shapes.small)
                                .background(MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.45f))
                                .padding(horizontal = 12.dp, vertical = 6.dp)
                        ) {
                            WikiRichText(
                                spans = line.originalSpans,
                                style = MaterialTheme.typography.labelLarge.copy(
                                    fontWeight = FontWeight.Bold,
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
                    } else {
                        val showOrig = mode != 2 && line.originalSpans.isNotEmpty()
                        val showTran = mode != 1 && line.translationSpans.isNotEmpty()
                        if (!showOrig && !showTran) return@forEach

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.Top
                        ) {
                            if (sheet.hasTimeCodes) {
                                AnimatedVisibility(
                                    visible = showTime,
                                    enter = wikiExpandHorizontallyTransition(),
                                    exit = wikiCollapseHorizontallyTransition()
                                ) {
                                    Row(verticalAlignment = Alignment.Top) {
                                        Box(
                                            modifier = Modifier
                                                .width(56.dp)
                                                .padding(top = 3.dp)
                                        ) {
                                            if (line.timeCode.isNotBlank()) {
                                                Surface(
                                                    shape = CircleShape,
                                                    color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.8f)
                                                ) {
                                                    Text(
                                                        text = line.timeCode.substringBefore("."),
                                                        style = MaterialTheme.typography.labelSmall.copy(
                                                            fontFamily = ThbCodeFontFamily,
                                                            fontSize = 10.sp
                                                        ),
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                                    )
                                                }
                                            }
                                        }
                                        Spacer(Modifier.width(6.dp))
                                    }
                                }
                            }

                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                if (showOrig) {
                                    WikiRichText(
                                        spans = line.originalSpans,
                                        style = MaterialTheme.typography.bodyLarge.copy(
                                            fontWeight = FontWeight.Medium,
                                            lineHeight = (23f * fontScale).sp,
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
                                if (showTran) {
                                    WikiRichText(
                                        spans = line.translationSpans,
                                        style = MaterialTheme.typography.bodyMedium.copy(
                                            lineHeight = (21f * fontScale).sp,
                                            color = if (mode == 2) {
                                                MaterialTheme.colorScheme.onSurface
                                            } else {
                                                MaterialTheme.colorScheme.onSurfaceVariant
                                            }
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
            Spacer(Modifier.height(2.dp))
        }
    }
}
