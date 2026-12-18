package cc.thbwiki.reader.ui.components.templates

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cc.thbwiki.reader.data.model.WikiBlock
import cc.thbwiki.reader.ui.components.WikiRichText

/**
 * Editorial light-novel reading card for THBWiki `模板:引用小说` (`<div class="novel-text">`).
 * Features airy book-page typography, ornate `✦` scene breaks, centered headers, and right-aligned signatures.
 */
@Composable
fun NovelSectionCard(
    section: WikiBlock.NovelSection,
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
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
        border = BorderStroke(0.6.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)),
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp, vertical = 18.dp),
            verticalArrangement = Arrangement.spacedBy(11.dp)
        ) {
            section.paragraphs.forEach { para ->
                when {
                    para.isSceneBreak -> {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center
                        ) {
                            HorizontalDivider(
                                modifier = Modifier.weight(1f),
                                thickness = 0.5.dp,
                                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)
                            )
                            Text(
                                text = "✦  ✦  ✦",
                                style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 3.sp),
                                color = MaterialTheme.colorScheme.primary.copy(alpha = 0.55f),
                                modifier = Modifier.padding(horizontal = 12.dp)
                            )
                            HorizontalDivider(
                                modifier = Modifier.weight(1f),
                                thickness = 0.5.dp,
                                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)
                            )
                        }
                    }

                    para.isHeader -> {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 4.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            WikiRichText(
                                spans = para.spans,
                                style = MaterialTheme.typography.titleMedium.copy(
                                    fontWeight = FontWeight.Bold,
                                    textAlign = TextAlign.Center,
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
                    }

                    para.isRightAligned -> {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 4.dp),
                            contentAlignment = Alignment.CenterEnd
                        ) {
                            WikiRichText(
                                spans = para.spans,
                                style = MaterialTheme.typography.bodyMedium.copy(
                                    textAlign = TextAlign.End,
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

                    else -> {
                        WikiRichText(
                            spans = para.spans,
                            style = MaterialTheme.typography.bodyLarge.copy(
                                fontSize = (15.5f * fontScale).sp,
                                lineHeight = (27f * fontScale).sp,
                                color = MaterialTheme.colorScheme.onSurface
                            ),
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
}
