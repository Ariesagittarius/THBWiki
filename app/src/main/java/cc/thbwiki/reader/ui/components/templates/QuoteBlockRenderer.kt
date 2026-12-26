package cc.thbwiki.reader.ui.components.templates

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cc.thbwiki.reader.data.model.WikiBlock
import cc.thbwiki.reader.ui.components.WikiRichText

/**
 * Editorial magazine-style borderless renderer for THBWiki quote blocks:
 * - [WikiBlock.QuoteStyle.CORNER_BRACKET]: airy typographic `「` / `」` pull-quote (`模板:Tquote`)
 * - [WikiBlock.QuoteStyle.DOUBLE_QUOTE]: airy typographic `“` / `”` pull-quote (`模板:Rquote` / `模板:Cquote 2`)
 * - [WikiBlock.QuoteStyle.CLASSIC]: refined vertical accent rail blockquote (`<blockquote>` / `模板:Quote`)
 */
@Composable
fun QuoteBlockEditorialCard(
    quote: WikiBlock.Quote,
    fontScale: Float,
    revealedHeimuIds: Set<String>,
    onToggleHeimu: (String) -> Unit,
    onWikiLinkClick: (String) -> Unit,
    onRedLinkClick: (String) -> Unit,
    onExternalLinkClick: (String) -> Unit,
    onFootnoteClick: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    when (quote.style) {
        WikiBlock.QuoteStyle.CLASSIC -> {
            val railColor = MaterialTheme.colorScheme.tertiary.copy(alpha = 0.68f)
            Column(
                modifier = modifier
                    .fillMaxWidth()
                    .padding(vertical = 4.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                WikiRichText(
                    spans = quote.spans,
                    style = MaterialTheme.typography.bodyMedium.copy(
                        lineHeight = (24f * fontScale).sp
                    ),
                    fontScale = fontScale,
                    revealedHeimuIds = revealedHeimuIds,
                    onToggleHeimu = onToggleHeimu,
                    onWikiLinkClick = onWikiLinkClick,
                    onRedLinkClick = onRedLinkClick,
                    onExternalLinkClick = onExternalLinkClick,
                    onFootnoteClick = onFootnoteClick,
                    modifier = Modifier
                        .fillMaxWidth()
                        .drawBehind {
                            val barW = 2.5.dp.toPx()
                            val radius = barW / 2f
                            drawRoundRect(
                                color = railColor,
                                topLeft = Offset.Zero,
                                size = Size(barW, size.height),
                                cornerRadius = CornerRadius(radius, radius)
                            )
                        }
                        .padding(start = 16.5.dp, top = 2.dp, bottom = 2.dp)
                )
                if (quote.attributionSpans.isNotEmpty()) {
                    WikiRichText(
                        spans = quote.attributionSpans,
                        style = MaterialTheme.typography.bodySmall.copy(
                            textAlign = TextAlign.End,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        ),
                        fontScale = fontScale,
                        revealedHeimuIds = revealedHeimuIds,
                        onToggleHeimu = onToggleHeimu,
                        onWikiLinkClick = onWikiLinkClick,
                        onRedLinkClick = onRedLinkClick,
                        onExternalLinkClick = onExternalLinkClick,
                        onFootnoteClick = onFootnoteClick,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 16.dp, end = 4.dp)
                    )
                }
            }
        }

        WikiBlock.QuoteStyle.CORNER_BRACKET,
        WikiBlock.QuoteStyle.DOUBLE_QUOTE -> {
            val isCornerBracket = quote.style == WikiBlock.QuoteStyle.CORNER_BRACKET
            val openGlyph = if (isCornerBracket) "「" else "“"
            val closeGlyph = if (isCornerBracket) "」" else "”"
            val glyphColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.44f)
            val ruleColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.48f)

            Column(
                modifier = modifier
                    .fillMaxWidth()
                    .padding(vertical = 10.dp, horizontal = 4.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                HorizontalDivider(
                    modifier = Modifier
                        .width(44.dp)
                        .align(Alignment.CenterHorizontally),
                    thickness = 1.dp,
                    color = ruleColor
                )

                // Custom 3-slot layout places open glyph at TopStart and close glyph at BottomEnd
                // without querying child intrinsics (100% SubcomposeLayout-safe).
                Layout(
                    content = {
                        Text(
                            text = openGlyph,
                            color = glyphColor,
                            fontSize = if (isCornerBracket) 30.sp else 36.sp,
                            lineHeight = 32.sp,
                            fontFamily = if (isCornerBracket) FontFamily.Default else FontFamily.Serif,
                            fontWeight = FontWeight.Light,
                            modifier = Modifier.padding(end = 2.dp)
                        )
                        WikiRichText(
                            spans = quote.spans,
                            style = MaterialTheme.typography.bodyLarge.copy(
                                fontSize = (15.5f * fontScale).sp,
                                lineHeight = (26.5f * fontScale).sp,
                                color = MaterialTheme.colorScheme.onSurface
                            ),
                            fontScale = fontScale,
                            revealedHeimuIds = revealedHeimuIds,
                            onToggleHeimu = onToggleHeimu,
                            onWikiLinkClick = onWikiLinkClick,
                            onRedLinkClick = onRedLinkClick,
                            onExternalLinkClick = onExternalLinkClick,
                            onFootnoteClick = onFootnoteClick,
                            modifier = Modifier.padding(horizontal = 4.dp, vertical = 6.dp)
                        )
                        Text(
                            text = closeGlyph,
                            color = glyphColor,
                            fontSize = if (isCornerBracket) 30.sp else 36.sp,
                            lineHeight = 32.sp,
                            fontFamily = if (isCornerBracket) FontFamily.Default else FontFamily.Serif,
                            fontWeight = FontWeight.Light,
                            modifier = Modifier.padding(start = 2.dp)
                        )
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 2.dp)
                ) { measurables, constraints ->
                    val loose = constraints.copy(minWidth = 0, minHeight = 0)
                    val openPlaceable = measurables[0].measure(loose)
                    val closePlaceable = measurables[2].measure(loose)
                    val maxBodyWidth = if (constraints.hasBoundedWidth) {
                        (constraints.maxWidth - openPlaceable.width - closePlaceable.width).coerceAtLeast(0)
                    } else {
                        constraints.maxWidth
                    }
                    val bodyPlaceable = measurables[1].measure(
                        loose.copy(minWidth = maxBodyWidth.coerceAtMost(constraints.maxWidth), maxWidth = maxBodyWidth)
                    )
                    val width = if (constraints.hasBoundedWidth) {
                        constraints.maxWidth
                    } else {
                        openPlaceable.width + bodyPlaceable.width + closePlaceable.width
                    }
                    val height = maxOf(openPlaceable.height, bodyPlaceable.height, closePlaceable.height)
                    layout(width, height) {
                        openPlaceable.placeRelative(0, 0)
                        bodyPlaceable.placeRelative(openPlaceable.width, 0)
                        closePlaceable.placeRelative(
                            x = (width - closePlaceable.width).coerceAtLeast(openPlaceable.width + bodyPlaceable.width),
                            y = (height - closePlaceable.height).coerceAtLeast(0)
                        )
                    }
                }

                if (quote.attributionSpans.isNotEmpty()) {
                    WikiRichText(
                        spans = quote.attributionSpans,
                        style = MaterialTheme.typography.bodySmall.copy(
                            textAlign = TextAlign.End,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        ),
                        fontScale = fontScale,
                        revealedHeimuIds = revealedHeimuIds,
                        onToggleHeimu = onToggleHeimu,
                        onWikiLinkClick = onWikiLinkClick,
                        onRedLinkClick = onRedLinkClick,
                        onExternalLinkClick = onExternalLinkClick,
                        onFootnoteClick = onFootnoteClick,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp)
                    )
                }

                HorizontalDivider(
                    modifier = Modifier
                        .width(44.dp)
                        .align(Alignment.CenterHorizontally),
                    thickness = 1.dp,
                    color = ruleColor
                )
            }
        }
    }
}
