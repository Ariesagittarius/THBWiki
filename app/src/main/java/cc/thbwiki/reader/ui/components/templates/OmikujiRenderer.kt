package cc.thbwiki.reader.ui.components.templates

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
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
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cc.thbwiki.reader.data.model.GalleryImage
import cc.thbwiki.reader.data.model.WikiBlock
import cc.thbwiki.reader.ui.components.WikiRichText
import cc.thbwiki.reader.ui.components.expressivePressMotion
import coil.compose.AsyncImage

private val OmikujiCrimsonLight = Color(0xFFD0104C)
private val OmikujiCrimsonDark = Color(0xFFFF6B8B)
private val OmikujiPaperLight = Color(0xFFF6EFE1)
private val OmikujiPaperDark = Color(0xFF28221E)
private val OmikujiInkLight = Color(0xFF1D1815)
private val OmikujiInkDark = Color(0xFFF3EAE0)

/**
 * Decoupled renderer for THBWiki `模板:幻存神签展示` (`.omikuji-container`):
 * 1. Illustration & Artist Card (`.omikuji-pic`)
 * 2. Authentic Shrine Omikuji Slip with double crimson border, header, nameplate,
 *    vertical-rl verse, and grouped fortune items (`.omikuji-paper`)
 * 3. Editorial Commentary Card (`.omikuji-comment`)
 */
@Composable
fun OmikujiEditorialCard(
    omikuji: WikiBlock.Omikuji,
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
    val isDark = cc.thbwiki.reader.ui.theme.LocalThbDarkTheme.current
    val crimson = if (isDark) OmikujiCrimsonDark else OmikujiCrimsonLight
    val paperBg = if (isDark) OmikujiPaperDark else OmikujiPaperLight
    val inkColor = if (isDark) OmikujiInkDark else OmikujiInkLight
    val mutedInk = inkColor.copy(alpha = 0.72f)

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        // 1. Illustration & Artist Card
        if (omikuji.image != null || omikuji.artistSpans.isNotEmpty()) {
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLowest,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)),
                tonalElevation = 1.dp,
                modifier = Modifier.widthIn(max = 320.dp)
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    omikuji.image?.let { img ->
                        val imgInteraction = remember(img.thumbnailUrl) { MutableInteractionSource() }
                        AsyncImage(
                            model = img.thumbnailUrl,
                            contentDescription = img.caption.ifBlank { omikuji.characterName },
                            contentScale = ContentScale.FillWidth,
                            modifier = Modifier
                                .fillMaxWidth()
                                .expressivePressMotion(imgInteraction, pressedScale = 0.985f)
                                .clickable(
                                    interactionSource = imgInteraction,
                                    indication = androidx.compose.material3.ripple()
                                ) { onImageClick(img) }
                        )
                    }
                    if (omikuji.artistSpans.isNotEmpty()) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            WikiRichText(
                                spans = omikuji.artistSpans,
                                style = MaterialTheme.typography.bodySmall.copy(
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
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

        // 2. Authentic Shrine Omikuji Slip (.omikuji-paper)
        val hasPaperContent = omikuji.numberText.isNotBlank() ||
            omikuji.statusText.isNotBlank() ||
            omikuji.characterName.isNotBlank() ||
            omikuji.remarkLines.isNotEmpty() ||
            omikuji.noteGroups.isNotEmpty()

        if (hasPaperContent) {
            Surface(
                shape = RoundedCornerShape(6.dp),
                color = paperBg,
                shadowElevation = 2.dp,
                border = BorderStroke(1.dp, crimson.copy(alpha = 0.18f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 380.dp)
            ) {
                // Outer crimson border
                Box(
                    modifier = Modifier
                        .padding(10.dp)
                        .border(2.5.dp, crimson)
                        .padding(3.5.dp)
                        // Inner hairline crimson border
                        .border(1.2.dp, crimson)
                        .padding(horizontal = 12.dp, vertical = 10.dp)
                ) {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        // Header Row: 第 20 号 | 吉凶分界线
                        if (omikuji.numberText.isNotBlank() || omikuji.statusText.isNotBlank()) {
                            val showSplitDivider = omikuji.numberText.isNotBlank() && omikuji.statusText.isNotBlank()
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .then(
                                        if (showSplitDivider) {
                                            Modifier.drawBehind {
                                                val vPad = 6.dp.toPx()
                                                val contentH = (size.height - vPad * 2f).coerceAtLeast(0f)
                                                val lineH = contentH * 0.8f
                                                val topY = vPad + (contentH - lineH) * 0.5f
                                                val x = size.width * 0.42f
                                                drawLine(
                                                    color = crimson,
                                                    start = Offset(x, topY),
                                                    end = Offset(x, topY + lineH),
                                                    strokeWidth = 1.8.dp.toPx()
                                                )
                                            }
                                        } else {
                                            Modifier
                                        }
                                    )
                                    .padding(vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                if (omikuji.numberText.isNotBlank()) {
                                    Box(
                                        modifier = Modifier
                                            .weight(0.42f)
                                            .padding(horizontal = 6.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            text = omikuji.numberText,
                                            style = MaterialTheme.typography.titleMedium.copy(
                                                fontWeight = FontWeight.Bold,
                                                fontSize = (18f * fontScale).sp,
                                                color = inkColor
                                            ),
                                            textAlign = TextAlign.Center
                                        )
                                    }
                                }
                                if (omikuji.statusText.isNotBlank()) {
                                    Box(
                                        modifier = Modifier
                                            .weight(0.58f)
                                            .padding(horizontal = 6.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            text = omikuji.statusText,
                                            style = MaterialTheme.typography.headlineSmall.copy(
                                                fontWeight = FontWeight.ExtraBold,
                                                fontSize = ((if (omikuji.isSpecialStatus) 23f else 21f) * fontScale).sp,
                                                color = if (omikuji.isSpecialStatus) crimson else inkColor,
                                                letterSpacing = 1.sp
                                            ),
                                            textAlign = TextAlign.Center,
                                            modifier = if (omikuji.isSpecialStatus) {
                                                Modifier.rotate(-4f)
                                            } else Modifier
                                        )
                                    }
                                }
                            }
                            HorizontalDivider(
                                color = crimson,
                                thickness = 1.6.dp,
                                modifier = Modifier.fillMaxWidth(0.96f)
                            )
                        }

                        // Character Nameplate (.omikuji-intro)
                        if (omikuji.characterTitle.isNotBlank() ||
                            omikuji.characterName.isNotBlank() ||
                            omikuji.characterAbility.isNotBlank()
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 12.dp, horizontal = 8.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                if (omikuji.characterTitle.isNotBlank()) {
                                    Text(
                                        text = omikuji.characterTitle,
                                        style = MaterialTheme.typography.bodySmall.copy(
                                            fontSize = (13f * fontScale).sp,
                                            color = mutedInk
                                        ),
                                        textAlign = TextAlign.Center
                                    )
                                }
                                if (omikuji.characterName.isNotBlank()) {
                                    val target = omikuji.characterTargetPage
                                    Text(
                                        text = omikuji.characterName,
                                        style = MaterialTheme.typography.headlineSmall.copy(
                                            fontWeight = FontWeight.Bold,
                                            fontSize = (24f * fontScale).sp,
                                            color = inkColor,
                                            letterSpacing = 2.sp
                                        ),
                                        textAlign = TextAlign.Center,
                                        modifier = if (!target.isNullOrBlank()) {
                                            Modifier.clickable { onWikiLinkClick(target) }
                                        } else Modifier
                                    )
                                }
                                if (omikuji.characterAbility.isNotBlank()) {
                                    Text(
                                        text = omikuji.characterAbility,
                                        style = MaterialTheme.typography.bodySmall.copy(
                                            fontSize = (13f * fontScale).sp,
                                            color = mutedInk
                                        ),
                                        textAlign = TextAlign.Center
                                    )
                                }
                            }
                            // Double crimson rule below intro (faithful to TemplateStyles)
                            HorizontalDivider(
                                color = crimson,
                                thickness = 1.2.dp,
                                modifier = Modifier.fillMaxWidth(0.96f)
                            )
                            Spacer(modifier = Modifier.height(2.5.dp))
                            HorizontalDivider(
                                color = crimson,
                                thickness = 2.4.dp,
                                modifier = Modifier.fillMaxWidth(0.96f)
                            )
                        }

                        // Vertical Right-to-Left Shrine Verse (.omikuji-remark)
                        if (omikuji.remarkLines.isNotEmpty()) {
                            val useVerticalRtl = omikuji.remarkLines.size <= 7 &&
                                omikuji.remarkLines.all { it.length <= 14 }
                            if (useVerticalRtl) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 18.dp, horizontal = 8.dp),
                                    horizontalArrangement = Arrangement.spacedBy(18.dp, Alignment.CenterHorizontally),
                                    verticalAlignment = Alignment.Top
                                ) {
                                    // Right-to-left column order (first line on the right)
                                    omikuji.remarkLines.asReversed().forEach { line ->
                                        Column(
                                            horizontalAlignment = Alignment.CenterHorizontally,
                                            verticalArrangement = Arrangement.spacedBy(2.dp)
                                        ) {
                                            line.forEach { ch ->
                                                Text(
                                                    text = ch.toString(),
                                                    style = MaterialTheme.typography.titleMedium.copy(
                                                        fontWeight = FontWeight.Medium,
                                                        fontSize = (18f * fontScale).sp,
                                                        lineHeight = (20f * fontScale).sp,
                                                        color = inkColor
                                                    )
                                                )
                                            }
                                        }
                                    }
                                }
                            } else {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 14.dp, horizontal = 10.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    omikuji.remarkLines.forEach { line ->
                                        Text(
                                            text = line,
                                            style = MaterialTheme.typography.titleMedium.copy(
                                                fontWeight = FontWeight.Medium,
                                                fontSize = (16f * fontScale).sp,
                                                color = inkColor
                                            ),
                                            textAlign = TextAlign.Center
                                        )
                                    }
                                }
                            }
                            if (omikuji.noteGroups.isNotEmpty()) {
                                HorizontalDivider(
                                    color = crimson,
                                    thickness = 1.6.dp,
                                    modifier = Modifier.fillMaxWidth(0.96f)
                                )
                            }
                        }

                        // Fortune Note Groups (.omikuji-note)
                        omikuji.noteGroups.forEachIndexed { gIdx, group ->
                            if (gIdx > 0) {
                                HorizontalDivider(
                                    color = crimson.copy(alpha = 0.78f),
                                    thickness = 1.4.dp,
                                    modifier = Modifier
                                        .fillMaxWidth(0.82f)
                                        .padding(vertical = 2.dp)
                                )
                            }
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 12.dp, horizontal = 8.dp),
                                verticalArrangement = Arrangement.spacedBy(7.dp)
                            ) {
                                group.forEach { itemSpans ->
                                    WikiRichText(
                                        spans = itemSpans,
                                        style = MaterialTheme.typography.bodyMedium.copy(
                                            fontSize = (14.5f * fontScale).sp,
                                            lineHeight = (21f * fontScale).sp,
                                            color = inkColor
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
        }

        // 3. Editorial Commentary Card (.omikuji-comment)
        if (omikuji.commentHeaderSpans.isNotEmpty() || omikuji.commentParagraphs.isNotEmpty()) {
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                border = BorderStroke(1.dp, crimson.copy(alpha = 0.28f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 380.dp)
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 18.dp, vertical = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    if (omikuji.commentHeaderSpans.isNotEmpty()) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .width(3.5.dp)
                                    .height(16.dp)
                                    .clip(RoundedCornerShape(2.dp))
                                    .background(crimson)
                            )
                            WikiRichText(
                                spans = omikuji.commentHeaderSpans,
                                style = MaterialTheme.typography.titleSmall.copy(
                                    fontWeight = FontWeight.Bold,
                                    color = crimson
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
                    omikuji.commentParagraphs.forEach { pSpans ->
                        WikiRichText(
                            spans = pSpans,
                            style = MaterialTheme.typography.bodyMedium.copy(
                                color = MaterialTheme.colorScheme.onSurface,
                                lineHeight = (23f * fontScale).sp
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
