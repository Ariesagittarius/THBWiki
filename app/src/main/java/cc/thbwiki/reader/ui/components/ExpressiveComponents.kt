package cc.thbwiki.reader.ui.components

import android.os.Build
import androidx.compose.animation.CapturedAnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.ClickableText
import androidx.compose.foundation.text.InlineTextContent
import androidx.compose.foundation.text.appendInlineContent
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Search
import cc.thbwiki.reader.ui.theme.ThbCodeFontFamily
import androidx.compose.material3.ContainedLoadingIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.takeOrElse
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.isSpecified
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.isCrossWindowBlurEnabled
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.Placeholder
import androidx.compose.ui.text.PlaceholderVerticalAlign
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.BaselineShift
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import cc.thbwiki.reader.data.model.GalleryImage
import cc.thbwiki.reader.data.model.WikiInlineSpan
import cc.thbwiki.reader.data.model.WikiNamespace
import cc.thbwiki.reader.data.model.WikiPageSummary
import cc.thbwiki.reader.ui.components.templates.LatexDisplayMathCard
import cc.thbwiki.reader.ui.components.templates.LatexMathEngine
import cc.thbwiki.reader.ui.theme.LocalThbReduceMotion
import cc.thbwiki.reader.ui.theme.ThbColors
import coil.compose.AsyncImage

/**
 * Subtle ACG 4-point Touhou sparkle motif drawn natively via Compose Canvas.
 */
@Composable
fun TouhouSparkleIcon(
    modifier: Modifier = Modifier,
    color: Color = MaterialTheme.colorScheme.primary,
    size: Dp = 16.dp
) {
    Canvas(modifier = modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val cx = w / 2f
        val cy = h / 2f
        val inner = w * 0.17f
        val path = Path().apply {
            moveTo(cx, 0f)
            lineTo(cx + inner, cy - inner)
            lineTo(w, cy)
            lineTo(cx + inner, cy + inner)
            lineTo(cx, h)
            lineTo(cx - inner, cy + inner)
            lineTo(0f, cy)
            lineTo(cx - inner, cy - inner)
            close()
        }
        drawPath(path, color = color)
    }
}

/**
 * Tactile spring-scaled card powered by Material 3 Expressive MotionScheme.
 */
@Composable
fun ExpressiveSpringCard(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    containerColor: Color = MaterialTheme.colorScheme.surfaceContainerLowest,
    borderColor: Color = MaterialTheme.colorScheme.outlineVariant,
    shape: RoundedCornerShape = RoundedCornerShape(22.dp),
    content: @Composable () -> Unit
) {
    val reduceMotion = cc.thbwiki.reader.ui.theme.LocalThbReduceMotion.current
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed && !reduceMotion) 0.972f else 1f,
        animationSpec = if (reduceMotion) snap() else MaterialTheme.motionScheme.fastSpatialSpec(),
        label = "springCardScale"
    )

    Surface(
        modifier = modifier
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(shape)
            .clickable(
                interactionSource = interactionSource,
                indication = androidx.compose.material3.ripple(),
                onClick = onClick
            ),
        shape = shape,
        color = containerColor,
        border = BorderStroke(1.dp, borderColor),
        tonalElevation = 0.dp
    ) {
        content()
    }
}

/**
 * Material 3 Expressive morphing-shape LoadingIndicator with optional caption.
 */
@Composable
fun ExpressiveLoadingView(
    message: String = "少女祈祷中…",
    modifier: Modifier = Modifier,
    contained: Boolean = true
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        if (contained) {
            ContainedLoadingIndicator(
                containerColor = MaterialTheme.colorScheme.primaryContainer,
                indicatorColor = MaterialTheme.colorScheme.primary
            )
        } else {
            LoadingIndicator(color = MaterialTheme.colorScheme.primary)
        }
        if (message.isNotBlank()) {
            Spacer(Modifier.height(14.dp))
            Text(
                text = message,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
fun NamespacePill(
    namespaceId: Int,
    modifier: Modifier = Modifier
) {
    val ns = WikiNamespace.fromId(namespaceId)
    val isTalk = cc.thbwiki.reader.data.model.WikiNamespaceMapper.isTalkNamespace(namespaceId)
    val label = cc.thbwiki.reader.data.model.WikiNamespaceMapper.labelForId(namespaceId)
    val (bg, fg) = when {
        isTalk || namespaceId == 2600 ->
            MaterialTheme.colorScheme.tertiaryContainer to MaterialTheme.colorScheme.onTertiaryContainer
        ns == WikiNamespace.DIALOGUE ->
            MaterialTheme.colorScheme.secondaryContainer to MaterialTheme.colorScheme.onSecondaryContainer
        ns == WikiNamespace.LYRICS ->
            MaterialTheme.colorScheme.tertiaryContainer to MaterialTheme.colorScheme.onTertiaryContainer
        ns == WikiNamespace.OMAKETXT ->
            MaterialTheme.colorScheme.primaryContainer to MaterialTheme.colorScheme.onPrimaryContainer
        else ->
            MaterialTheme.colorScheme.surfaceContainerHigh to MaterialTheme.colorScheme.onSurfaceVariant
    }
    Surface(
        modifier = modifier,
        shape = CircleShape,
        color = bg
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = fg,
            maxLines = 1,
            softWrap = false,
            modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp)
        )
    }
}

@Composable
fun WikiPageCard(
    page: WikiPageSummary,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    ExpressiveSpringCard(
        onClick = onClick,
        modifier = modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (!page.thumbnailUrl.isNullOrBlank()) {
                AsyncImage(
                    model = page.thumbnailUrl,
                    contentDescription = page.displayTitle,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(64.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainerLow)
                )
                Spacer(Modifier.width(14.dp))
            } else {
                Box(
                    modifier = Modifier
                        .size(56.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.AutoAwesome,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(22.dp)
                    )
                }
                Spacer(Modifier.width(14.dp))
            }

            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = page.displayTitle,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    if (page.namespace != 0) {
                        NamespacePill(page.namespace)
                    }
                }
                if (page.description.isNotBlank()) {
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = page.description,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

/**
 * Clean, high-weight solid-color editorial heading inspired by Google Arts & Culture
 * (no decorative sparkles or divider bars).
 */
@Composable
fun TouhouStarSectionHeader(
    title: String,
    modifier: Modifier = Modifier,
    titleSpans: List<WikiInlineSpan> = emptyList(),
    fontScale: Float = 1f,
    revealedHeimuIds: Set<String> = emptySet(),
    onToggleHeimu: (String) -> Unit = {},
    onWikiLinkClick: (String) -> Unit = {},
    onRedLinkClick: (String) -> Unit = {},
    onExternalLinkClick: (String) -> Unit = {},
    onFootnoteClick: (String) -> Unit = {}
) {
    val headingStyle = MaterialTheme.typography.headlineSmall.copy(
        fontWeight = FontWeight.Bold,
        letterSpacing = (-0.15).sp,
        color = MaterialTheme.colorScheme.primary
    )
    if (titleSpans.isNotEmpty()) {
        WikiRichText(
            spans = titleSpans,
            style = headingStyle,
            fontScale = fontScale,
            revealedHeimuIds = revealedHeimuIds,
            onToggleHeimu = onToggleHeimu,
            onWikiLinkClick = onWikiLinkClick,
            onRedLinkClick = onRedLinkClick,
            onExternalLinkClick = onExternalLinkClick,
            onFootnoteClick = onFootnoteClick,
            modifier = modifier
                .fillMaxWidth()
                .padding(top = 26.dp, bottom = 6.dp)
        )
    } else {
        Text(
            text = title,
            style = headingStyle,
            color = MaterialTheme.colorScheme.primary,
            modifier = modifier
                .fillMaxWidth()
                .padding(top = 26.dp, bottom = 6.dp)
        )
    }
}

private fun parseSafeColorHex(hex: String?): Color? {
    if (hex.isNullOrBlank()) return null
    return runCatching {
        val normalized = if (hex.length == 4 && hex.startsWith("#")) {
            "#${hex[1]}${hex[1]}${hex[2]}${hex[2]}${hex[3]}${hex[3]}"
        } else {
            hex
        }
        Color(android.graphics.Color.parseColor(normalized))
    }.getOrNull()
}

/**
 * Interactive native rich text renderer supporting:
 * - Internal Wiki Links (navigates natively)
 * - External Links (with ↗ indicator)
 * - Red Links (shows toast/snackbar hint instead of dead fetch)
 * - Inline colors (<span style="color:...">) & <big> emphasis
 * - Heimu (黑幕) tap-to-reveal inline spoilers!
 * - Footnote superscript pills
 * - Japanese Ruby furigana
 */
@Suppress("DEPRECATION")
private sealed interface WikiRichSegment {
    data class Inline(val spans: List<WikiInlineSpan>) : WikiRichSegment
    data class DisplayMath(val formula: WikiInlineSpan.MathFormula) : WikiRichSegment
}

private fun splitRichSegments(spans: List<WikiInlineSpan>): List<WikiRichSegment> {
    val result = mutableListOf<WikiRichSegment>()
    val currentInline = mutableListOf<WikiInlineSpan>()
    for (span in spans) {
        if (span is WikiInlineSpan.MathFormula && LatexMathEngine.isDisplayFormula(span.latex)) {
            if (currentInline.isNotEmpty()) {
                result += WikiRichSegment.Inline(currentInline.toList())
                currentInline.clear()
            }
            result += WikiRichSegment.DisplayMath(span)
        } else {
            currentInline += span
        }
    }
    if (currentInline.isNotEmpty()) {
        result += WikiRichSegment.Inline(currentInline.toList())
    }
    return result
}

@Composable
fun WikiRichText(
    spans: List<WikiInlineSpan>,
    modifier: Modifier = Modifier,
    style: TextStyle = MaterialTheme.typography.bodyLarge,
    fontScale: Float = 1f,
    revealedHeimuIds: Set<String> = emptySet(),
    onToggleHeimu: (String) -> Unit = {},
    onWikiLinkClick: (String) -> Unit = {},
    onRedLinkClick: (String) -> Unit = {},
    onExternalLinkClick: (String) -> Unit = {},
    onFootnoteClick: (String) -> Unit = {}
) {
    val segments = remember(spans) { splitRichSegments(spans) }
    var activeTooltip by remember(spans) { mutableStateOf<String?>(null) }

    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        segments.forEach { segment ->
            when (segment) {
                is WikiRichSegment.DisplayMath -> {
                    LatexDisplayMathCard(
                        latex = segment.formula.latex,
                        fallbackText = segment.formula.displayText,
                        fontScale = fontScale
                    )
                }

                is WikiRichSegment.Inline -> {
                    WikiRichTextInlineSegment(
                        spans = segment.spans,
                        style = style,
                        fontScale = fontScale,
                        revealedHeimuIds = revealedHeimuIds,
                        onToggleHeimu = onToggleHeimu,
                        onWikiLinkClick = onWikiLinkClick,
                        onRedLinkClick = onRedLinkClick,
                        onExternalLinkClick = onExternalLinkClick,
                        onFootnoteClick = onFootnoteClick,
                        onTooltipToggle = { hint ->
                            activeTooltip = if (activeTooltip == hint) null else hint
                        }
                    )
                }
            }
        }
        CapturedAnimatedVisibility(
            visible = activeTooltip != null,
            enter = wikiExpandTransition(),
            exit = wikiCollapseTransition()
        ) {
            val tooltipText = activeTooltip
            if (tooltipText != null) {
                Surface(
                    shape = MaterialTheme.shapes.small,
                    color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.85f),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { activeTooltip = null }
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "注释提示",
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.onTertiaryContainer
                        )
                        Text(
                            text = tooltipText,
                            style = MaterialTheme.typography.bodySmall.copy(fontSize = (12.5f * fontScale).sp),
                            color = MaterialTheme.colorScheme.onTertiaryContainer,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun WikiRichTextInlineSegment(
    spans: List<WikiInlineSpan>,
    style: TextStyle,
    fontScale: Float,
    revealedHeimuIds: Set<String>,
    onToggleHeimu: (String) -> Unit,
    onWikiLinkClick: (String) -> Unit,
    onRedLinkClick: (String) -> Unit,
    onExternalLinkClick: (String) -> Unit,
    onFootnoteClick: (String) -> Unit,
    onTooltipToggle: (String) -> Unit
) {
    val density = LocalDensity.current
    val haptic = LocalHapticFeedback.current
    val primaryColor = MaterialTheme.colorScheme.primary
    val tertiaryColor = MaterialTheme.colorScheme.tertiary
    val externalColor = MaterialTheme.colorScheme.tertiary
    val onSurface = MaterialTheme.colorScheme.onSurface
    val onSurfaceVariant = MaterialTheme.colorScheme.onSurfaceVariant
    val outlineVariant = MaterialTheme.colorScheme.outlineVariant
    val surfaceHigh = MaterialTheme.colorScheme.surfaceContainerHigh
    val surfaceHighest = MaterialTheme.colorScheme.surfaceContainerHighest
    val secondaryContainer = MaterialTheme.colorScheme.secondaryContainer
    val onSecondaryContainer = MaterialTheme.colorScheme.onSecondaryContainer
    val currentOnExternalLinkClick by rememberUpdatedState(onExternalLinkClick)
    val isDarkTheme = cc.thbwiki.reader.ui.theme.LocalThbDarkTheme.current
    val redLinkColor = if (isDarkTheme) ThbColors.RedLinkDark else ThbColors.RedLink
    val heimuMaskColor = if (isDarkTheme) ThbColors.HeimuMaskDark else ThbColors.HeimuMask
    val dubiousCitationColor = if (isDarkTheme) Color(0xFFFFCA6B) else Color(0xFFB86B00)
    val verifiedCitationColor = primaryColor
    val fanworkCitationColor = tertiaryColor

    val baseFontSize = if (style.fontSize.value.isFinite() && style.fontSize.value > 0f) {
        style.fontSize
    } else {
        15.sp
    }
    val scaledFontSize = baseFontSize * fontScale
    val defaultTextColor = style.color.takeOrElse { onSurface }
    val defaultFontWeight = style.fontWeight ?: FontWeight.Normal
    val mathTextSizePx = with(density) { (scaledFontSize * 1.06f).toPx() }
    val mathPadPx = with(density) { 2.dp.roundToPx() }
    val onSurfaceArgb = defaultTextColor.toArgb()

    val (annotated, scopeRanges, inlineContent) = remember(
        spans,
        revealedHeimuIds,
        primaryColor,
        tertiaryColor,
        dubiousCitationColor,
        defaultTextColor,
        defaultFontWeight,
        isDarkTheme,
        fontScale,
        mathTextSizePx,
        onSurfaceArgb
    ) {
        val ranges = mutableListOf<Pair<IntRange, WikiInlineSpan.SourceCitationKind>>()
        val contentMap = mutableMapOf<String, InlineTextContent>()
        var mathCounter = 0
        var inlineImageCounter = 0
        var searchActionCounter = 0

        fun buildTextShadow(shadowColorHex: String?, blurDp: Float): Shadow? {
            if (shadowColorHex.isNullOrBlank()) return null
            val col = parseSafeColorHex(shadowColorHex) ?: return null
            val blurPx = with(density) { blurDp.coerceIn(1.5f, 14f).dp.toPx() }
            return Shadow(
                color = col.copy(alpha = if (isDarkTheme) 0.90f else 0.78f),
                offset = Offset.Zero,
                blurRadius = blurPx
            )
        }

        val str = buildAnnotatedString {
            fun appendSpan(span: WikiInlineSpan) {
                when (span) {
                    is WikiInlineSpan.Text -> {
                        val customColor = parseSafeColorHex(span.colorHex)?.let {
                            adaptInlineColorForTheme(it, isDarkTheme)
                        }
                        val decoration = when {
                            span.strikethrough && span.underline ->
                                TextDecoration.combine(listOf(TextDecoration.LineThrough, TextDecoration.Underline))
                            span.strikethrough -> TextDecoration.LineThrough
                            span.underline -> TextDecoration.Underline
                            else -> TextDecoration.None
                        }
                        val effectiveScale = when {
                            kotlin.math.abs(span.fontScale - 1f) > 0.04f -> span.fontScale
                            span.large -> 1.18f
                            span.small -> 0.84f
                            else -> 1f
                        }
                        val resolvedSize = when {
                            span.superscript || span.subscript -> (scaledFontSize * 0.76f)
                            kotlin.math.abs(effectiveScale - 1f) > 0.04f -> (scaledFontSize * effectiveScale)
                            else -> androidx.compose.ui.unit.TextUnit.Unspecified
                        }
                        val resolvedShift = when {
                            span.superscript -> BaselineShift.Superscript
                            span.subscript -> BaselineShift.Subscript
                            else -> null
                        }
                        val resolvedBg = when {
                            span.code -> surfaceHigh
                            !span.backgroundColorHex.isNullOrBlank() ->
                                parseSafeColorHex(span.backgroundColorHex)?.copy(alpha = if (isDarkTheme) 0.28f else 0.22f)
                                    ?: Color.Unspecified
                            else -> Color.Unspecified
                        }
                        val resolvedWeight = when {
                            span.bold -> FontWeight.Bold
                            effectiveScale >= 1.15f && defaultFontWeight == FontWeight.Normal -> FontWeight.SemiBold
                            else -> defaultFontWeight
                        }
                        val resolvedColor = customColor ?: if (span.small && style.color == Color.Unspecified) {
                            onSurfaceVariant
                        } else {
                            defaultTextColor
                        }
                        withStyle(
                            SpanStyle(
                                color = resolvedColor,
                                fontWeight = resolvedWeight,
                                fontStyle = if (span.italic) FontStyle.Italic else FontStyle.Normal,
                                textDecoration = decoration,
                                fontFamily = if (span.code) ThbCodeFontFamily else null,
                                background = resolvedBg,
                                fontSize = resolvedSize,
                                baselineShift = resolvedShift,
                                shadow = buildTextShadow(span.shadowColorHex, span.shadowBlurDp)
                            )
                        ) {
                            append(span.text)
                        }
                    }

                    is WikiInlineSpan.Link -> {
                        val tag = when {
                            span.isExternal -> "EXT"
                            span.isRedLink -> "RED"
                            else -> "WIKI"
                        }
                        val payload = if (span.isExternal) span.externalUrl.orEmpty() else span.targetPage
                        val customLinkColor = if (!span.isRedLink) {
                            parseSafeColorHex(span.colorHex)?.let { adaptInlineColorForTheme(it, isDarkTheme) }
                        } else null
                        val linkColor = when {
                            span.isRedLink -> redLinkColor
                            customLinkColor != null -> customLinkColor
                            span.isExternal -> externalColor
                            else -> primaryColor
                        }
                        val linkDecoration = when {
                            span.strikethrough && span.underline ->
                                TextDecoration.combine(listOf(TextDecoration.LineThrough, TextDecoration.Underline))
                            span.strikethrough -> TextDecoration.LineThrough
                            span.underline -> TextDecoration.Underline
                            else -> TextDecoration.None
                        }
                        val linkSize = if (kotlin.math.abs(span.fontScale - 1f) > 0.04f) {
                            scaledFontSize * span.fontScale
                        } else {
                            androidx.compose.ui.unit.TextUnit.Unspecified
                        }
                        pushStringAnnotation(tag = tag, annotation = payload)
                        withStyle(
                            SpanStyle(
                                color = linkColor,
                                fontWeight = if (span.bold) FontWeight.Bold else FontWeight.Medium,
                                fontStyle = if (span.italic) FontStyle.Italic else FontStyle.Normal,
                                textDecoration = linkDecoration,
                                fontSize = linkSize,
                                shadow = buildTextShadow(span.shadowColorHex, span.shadowBlurDp)
                            )
                        ) {
                            append(span.text)
                            if (span.isExternal) {
                                append("↗")
                            }
                        }
                        pop()
                    }

                    is WikiInlineSpan.Heimu -> {
                        val revealed = span.id in revealedHeimuIds
                        pushStringAnnotation(tag = "HEIMU", annotation = span.id)
                        withStyle(
                            SpanStyle(
                                color = if (revealed) Color.White else heimuMaskColor,
                                background = heimuMaskColor
                            )
                        ) {
                            append(" ${span.text} ")
                        }
                        pop()
                    }

                    is WikiInlineSpan.FootnoteRef -> {
                        pushStringAnnotation(tag = "FOOTNOTE", annotation = span.footnoteId)
                        withStyle(
                            SpanStyle(
                                color = primaryColor,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                baselineShift = BaselineShift.Superscript
                            )
                        ) {
                            append("[${span.label}]")
                        }
                        pop()
                    }

                    is WikiInlineSpan.Ruby -> {
                        withStyle(SpanStyle(color = onSurface)) {
                            append(span.base)
                        }
                        if (span.annotation.isNotBlank()) {
                            withStyle(
                                SpanStyle(
                                    color = primaryColor.copy(alpha = 0.72f),
                                    fontSize = (10.5f * fontScale).sp,
                                    baselineShift = BaselineShift.Superscript
                                )
                            ) {
                                append(" ${span.annotation} ")
                            }
                        }
                    }

                    is WikiInlineSpan.SourceScope -> {
                        val start = length
                        span.children.forEach { child ->
                            appendSpan(child)
                        }
                        val end = length
                        if (end > start) {
                            ranges += (start until end) to span.kind
                        }
                    }

                    is WikiInlineSpan.SourceBadge -> {
                        val items = span.resolvedItems
                        val badgeToneColor = when (span.kind) {
                            WikiInlineSpan.SourceCitationKind.VERIFIED -> verifiedCitationColor
                            WikiInlineSpan.SourceCitationKind.DUBIOUS -> dubiousCitationColor
                            WikiInlineSpan.SourceCitationKind.FANWORK -> fanworkCitationColor
                        }
                        val bracketStyle = SpanStyle(
                            color = badgeToneColor.copy(alpha = 0.85f),
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Medium,
                            baselineShift = BaselineShift.Superscript
                        )
                        withStyle(bracketStyle) { append("[") }
                        items.forEachIndexed { idx, item ->
                            if (idx > 0) {
                                withStyle(bracketStyle) { append("、") }
                            }
                            val hasWiki = !item.targetPage.isNullOrBlank()
                            val hasExt = !item.externalUrl.isNullOrBlank()
                            val tag = when {
                                item.isRedLink && hasWiki -> "RED"
                                hasWiki -> "WIKI"
                                hasExt -> "EXT"
                                else -> null
                            }
                            val payload = item.targetPage ?: item.externalUrl.orEmpty()
                            val compactLabel = item.label.replace(' ', '\u00A0')
                            if (tag != null && payload.isNotBlank()) {
                                pushStringAnnotation(tag = tag, annotation = payload)
                            }
                            withStyle(
                                SpanStyle(
                                    color = if (item.isRedLink) redLinkColor else badgeToneColor.copy(alpha = 0.92f),
                                    fontSize = 10.sp,
                                    fontWeight = if (span.kind == WikiInlineSpan.SourceCitationKind.DUBIOUS) {
                                        FontWeight.SemiBold
                                    } else {
                                        FontWeight.Medium
                                    },
                                    baselineShift = BaselineShift.Superscript
                                )
                            ) {
                                append(compactLabel)
                            }
                            if (tag != null && payload.isNotBlank()) {
                                pop()
                            }
                        }
                        withStyle(bracketStyle) { append("]") }
                    }

                    is WikiInlineSpan.KeyCap -> {
                        withStyle(
                            SpanStyle(
                                color = onSurface,
                                background = surfaceHighest,
                                fontWeight = FontWeight.SemiBold,
                                fontFamily = ThbCodeFontFamily,
                                fontSize = (scaledFontSize * 0.88f)
                            )
                        ) {
                            append("\u00A0${span.text}\u00A0")
                        }
                    }

                    is WikiInlineSpan.MathFormula -> {
                        val rendered = LatexMathEngine.render(
                            latex = span.latex,
                            textSizePx = mathTextSizePx,
                            colorArgb = onSurfaceArgb,
                            paddingPx = mathPadPx
                        )
                        if (rendered != null) {
                            val id = "math_${mathCounter++}"
                            val widthSp = with(density) { rendered.widthPx.toSp() }
                            val heightSp = with(density) { rendered.heightPx.toSp() }
                            contentMap[id] = InlineTextContent(
                                placeholder = Placeholder(
                                    width = widthSp,
                                    height = heightSp,
                                    placeholderVerticalAlign = PlaceholderVerticalAlign.TextCenter
                                )
                            ) {
                                Image(
                                    bitmap = rendered.bitmap,
                                    contentDescription = span.displayText,
                                    contentScale = ContentScale.Fit,
                                    modifier = Modifier.fillMaxSize()
                                )
                            }
                            appendInlineContent(id, "[${span.displayText}]")
                        } else {
                            withStyle(
                                SpanStyle(
                                    color = onSecondaryContainer,
                                    background = secondaryContainer.copy(alpha = 0.55f),
                                    fontFamily = FontFamily.Serif,
                                    fontStyle = FontStyle.Italic,
                                    fontWeight = FontWeight.Medium
                                )
                            ) {
                                append("\u00A0${span.displayText}\u00A0")
                            }
                        }
                    }

                    is WikiInlineSpan.Tooltip -> {
                        val start = length
                        pushStringAnnotation(tag = "TOOLTIP", annotation = span.hint)
                        withStyle(
                            SpanStyle(
                                color = tertiaryColor,
                                fontWeight = FontWeight.Medium
                            )
                        ) {
                            append(span.text)
                        }
                        pop()
                        val end = length
                        if (end > start) {
                            ranges += (start until end) to WikiInlineSpan.SourceCitationKind.FANWORK
                        }
                    }

                    is WikiInlineSpan.InlineImage -> {
                        val id = "img_${inlineImageCounter++}"
                        val isUserAvatar = span.url.contains("avatar.thbwiki.cc/", ignoreCase = true) ||
                            span.url.contains("/avatars/", ignoreCase = true)
                        val rawW = (span.widthPx ?: if (isUserAvatar) 20 else 24).coerceAtLeast(8)
                        val rawH = (span.heightPx ?: if (isUserAvatar) 20 else 24).coerceAtLeast(8)
                        val boost = if (isUserAvatar) 1.0f else if (rawH <= 36 && rawW <= 96) 1.25f else 1.0f
                        val scale = boost * fontScale.coerceIn(0.85f, 1.35f)
                        var targetW = rawW * scale
                        var targetH = rawH * scale
                        val maxH = if (isUserAvatar) 24f else 48f
                        val maxW = if (isUserAvatar) 24f else 144f
                        if (targetH > maxH) {
                            val ratio = maxH / targetH
                            targetH = maxH
                            targetW *= ratio
                        }
                        if (targetW > maxW) {
                            val ratio = maxW / targetW
                            targetW = maxW
                            targetH *= ratio
                        }
                        val widthSp = with(density) { targetW.coerceAtLeast(10f).dp.toSp() }
                        val heightSp = with(density) { targetH.coerceAtLeast(8f).dp.toSp() }
                        val isPixelArt = !isUserAvatar && (span.widthPx ?: 999) <= 64 && (span.heightPx ?: 999) <= 64

                        contentMap[id] = InlineTextContent(
                            placeholder = Placeholder(
                                width = widthSp,
                                height = heightSp,
                                placeholderVerticalAlign = PlaceholderVerticalAlign.TextCenter
                            )
                        ) {
                            val maskedInline = shouldMaskRatedImage(span.url, span.contentRating)
                            val revealController = LocalRatedImageRevealController.current
                            if (maskedInline) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .clip(RoundedCornerShape(6.dp))
                                        .background(MaterialTheme.colorScheme.surfaceContainerHighest)
                                        .clickable { revealController?.reveal(span.url) },
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = span.contentRating.badgeLabel.ifBlank { "分级" },
                                        style = MaterialTheme.typography.labelSmall.copy(
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 9.sp
                                        ),
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1
                                    )
                                }
                            } else {
                                AsyncImage(
                                    model = span.url,
                                    contentDescription = span.alt,
                                    contentScale = if (isUserAvatar) ContentScale.Crop else ContentScale.Fit,
                                    filterQuality = when {
                                        isUserAvatar -> FilterQuality.Medium
                                        isPixelArt -> FilterQuality.None
                                        else -> FilterQuality.Low
                                    },
                                    modifier = if (isUserAvatar) {
                                        Modifier.fillMaxSize().clip(CircleShape)
                                    } else {
                                        Modifier.fillMaxSize()
                                    }
                                )
                            }
                        }

                        val linkTarget = span.linkTarget
                        if (!linkTarget.isNullOrBlank()) {
                            pushStringAnnotation(tag = "WIKI", annotation = linkTarget)
                        }
                        appendInlineContent(id, if (span.alt.isNotBlank()) "[${span.alt}]" else " ")
                        if (isUserAvatar) {
                            append(" ")
                        }
                        if (!linkTarget.isNullOrBlank()) {
                            pop()
                        }
                    }

                    is WikiInlineSpan.SearchAction -> {
                        val id = "search_action_${searchActionCounter++}"
                        val scale = fontScale.coerceIn(0.88f, 1.32f)
                        val pillW = (22f * scale).dp
                        val pillH = (18f * scale).dp
                        val iconSize = (11.5f * scale).dp
                        val widthSp = with(density) { (pillW + 4.dp).toSp() }
                        val heightSp = with(density) { pillH.toSp() }
                        val actionLabel = span.label.ifBlank { "流通检索" }

                        contentMap[id] = InlineTextContent(
                            placeholder = Placeholder(
                                width = widthSp,
                                height = heightSp,
                                placeholderVerticalAlign = PlaceholderVerticalAlign.TextCenter
                            )
                        ) {
                            Box(
                                modifier = Modifier.fillMaxSize(),
                                contentAlignment = Alignment.Center
                            ) {
                                Surface(
                                    shape = CircleShape,
                                    color = surfaceHigh.copy(alpha = 0.85f),
                                    border = BorderStroke(0.6.dp, outlineVariant.copy(alpha = 0.55f)),
                                    modifier = Modifier
                                        .size(width = pillW, height = pillH)
                                        .clip(CircleShape)
                                        .semantics {
                                            role = Role.Button
                                            contentDescription = actionLabel
                                        }
                                        .clickable {
                                            if (span.url.isNotBlank()) {
                                                currentOnExternalLinkClick(span.url)
                                            }
                                        }
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            imageVector = Icons.Rounded.Search,
                                            contentDescription = actionLabel,
                                            tint = onSurfaceVariant,
                                            modifier = Modifier.size(iconSize)
                                        )
                                    }
                                }
                            }
                        }

                        pushStringAnnotation(tag = "EXT", annotation = span.url)
                        appendInlineContent(id, "[$actionLabel]")
                        pop()
                    }
                }
            }

            for (span in spans) {
                appendSpan(span)
            }
        }
        Triple(str, ranges.toList(), contentMap.toMap())
    }

    val resolvedLineHeight = if (style.lineHeight.isSpecified) {
        style.lineHeight * fontScale
    } else {
        style.lineHeight
    }
    val perLineHeightStyle = (style.lineHeightStyle ?: LineHeightStyle.Default).copy(
        alignment = LineHeightStyle.Alignment.Center,
        trim = LineHeightStyle.Trim.None,
        mode = LineHeightStyle.Mode.PerLine
    )
    val scaledStyle = style.copy(
        fontSize = scaledFontSize,
        lineHeight = resolvedLineHeight,
        lineHeightStyle = perLineHeightStyle,
        color = defaultTextColor
    )

    var textLayoutResult by remember(annotated) { mutableStateOf<TextLayoutResult?>(null) }

    val needsFullWidth = style.textAlign == TextAlign.Center ||
        style.textAlign == TextAlign.End ||
        style.textAlign == TextAlign.Right
    val baseModifier = (if (needsFullWidth) Modifier.fillMaxWidth() else Modifier)
        .let { m ->
            if (scopeRanges.isNotEmpty()) {
                m.drawBehind {
                    val layout = textLayoutResult ?: return@drawBehind
                    val totalLen = layout.layoutInput.text.length
                    if (totalLen == 0) return@drawBehind
                    val corner = CornerRadius(5.dp.toPx(), 5.dp.toPx())
                    val topInset = 2.5.dp.toPx()
                    val bottomInset = 2.dp.toPx()
                    val horizPad = 2.dp.toPx()
                    val dashEffect = PathEffect.dashPathEffect(floatArrayOf(3.dp.toPx(), 2.5.dp.toPx()), 0f)
                    val strokeW = 1.dp.toPx()

                    for ((range, kind) in scopeRanges) {
                        val accentCol = when (kind) {
                            WikiInlineSpan.SourceCitationKind.VERIFIED -> verifiedCitationColor
                            WikiInlineSpan.SourceCitationKind.DUBIOUS -> dubiousCitationColor
                            WikiInlineSpan.SourceCitationKind.FANWORK -> fanworkCitationColor
                        }
                        val fillCol = accentCol.copy(
                            alpha = if (kind == WikiInlineSpan.SourceCitationKind.DUBIOUS) 0.16f else 0.10f
                        )
                        val underlineCol = accentCol.copy(
                            alpha = if (kind == WikiInlineSpan.SourceCitationKind.DUBIOUS) 0.62f else 0.44f
                        )
                        val safeStart = range.first.coerceIn(0, totalLen - 1)
                        val safeEndExcl = (range.last + 1).coerceIn(safeStart + 1, totalLen)
                        val startLine = layout.getLineForOffset(safeStart)
                        val endLine = layout.getLineForOffset(safeEndExcl - 1)
                        for (line in startLine..endLine) {
                            val segStart = if (line == startLine) safeStart else layout.getLineStart(line)
                            val segEnd = if (line == endLine) safeEndExcl else layout.getLineEnd(line, visibleEnd = true)
                            if (segEnd <= segStart) continue
                            val left = if (line == startLine) {
                                (layout.getHorizontalPosition(segStart, usePrimaryDirection = true) - horizPad).coerceAtLeast(0f)
                            } else {
                                (layout.getLineLeft(line) - horizPad).coerceAtLeast(0f)
                            }
                            val right = if (line == endLine) {
                                (layout.getBoundingBox((segEnd - 1).coerceAtLeast(segStart)).right + horizPad).coerceAtMost(size.width)
                            } else {
                                (layout.getLineRight(line) + horizPad).coerceAtMost(size.width)
                            }
                            if (right <= left) continue
                            val lineTop = layout.getLineTop(line) + topInset
                            val lineBottom = layout.getLineBottom(line) - bottomInset
                            if (lineBottom <= lineTop) continue
                            drawRoundRect(
                                color = fillCol,
                                topLeft = Offset(left, lineTop),
                                size = Size(right - left, lineBottom - lineTop),
                                cornerRadius = corner
                            )
                            drawLine(
                                color = underlineCol,
                                start = Offset(left + 2.dp.toPx(), lineBottom),
                                end = Offset(right - 2.dp.toPx(), lineBottom),
                                strokeWidth = strokeW,
                                pathEffect = dashEffect
                            )
                        }
                    }
                }
            } else {
                m
            }
        }
        .pointerInput(annotated) {
            detectTapGestures { pos ->
                val layout = textLayoutResult ?: return@detectTapGestures
                val offset = layout.getOffsetForPosition(pos)
                annotated.getStringAnnotations(start = offset, end = offset).firstOrNull()?.let { ann ->
                    when (ann.tag) {
                        "WIKI" -> if (ann.item.isNotBlank()) onWikiLinkClick(ann.item)
                        "RED" -> onRedLinkClick(ann.item)
                        "EXT" -> if (ann.item.isNotBlank()) onExternalLinkClick(ann.item)
                        "HEIMU" -> {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onToggleHeimu(ann.item)
                        }
                        "FOOTNOTE" -> onFootnoteClick(ann.item)
                        "TOOLTIP" -> {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onTooltipToggle(ann.item)
                        }
                    }
                }
            }
        }

    Text(
        text = annotated,
        style = scaledStyle,
        inlineContent = inlineContent,
        onTextLayout = { textLayoutResult = it },
        modifier = baseModifier
    )
}

/**
 * Lifts low-luminance inline wiki colors (e.g. dark blue/maroon/black HTML spans)
 * so they remain crisp and readable on dark surfaces without altering light mode.
 */
private fun adaptInlineColorForTheme(color: Color, isDarkTheme: Boolean): Color {
    if (!isDarkTheme) return color
    val luminance = 0.299f * color.red + 0.587f * color.green + 0.114f * color.blue
    if (luminance >= 0.44f) return color
    val hsv = FloatArray(3)
    android.graphics.Color.colorToHSV(color.toArgb(), hsv)
    hsv[1] = hsv[1].coerceAtMost(0.72f)
    hsv[2] = hsv[2].coerceAtLeast(0.84f)
    return Color(android.graphics.Color.HSVToColor((color.alpha * 255f).toInt().coerceIn(0, 255), hsv))
}

/**
 * Builds Compose 1.13 native cross-window blur [DialogProperties] with graceful fallback
 * when [WindowInfo.isCrossWindowBlurEnabled] is false (pre-Android 12, battery saver,
 * accessibility transparency-off, or reduce-motion).
 */
@Composable
fun rememberThbDialogProperties(
    usePlatformDefaultWidth: Boolean = true,
    blurBehindRadius: Dp = 18.dp,
    blurredScrimAlpha: Float = 0.42f,
    fallbackScrimAlpha: Float = 0.56f,
    windowShape: Shape? = null
): DialogProperties {
    val windowInfo = LocalWindowInfo.current
    val reduceMotion = LocalThbReduceMotion.current
    val blurEnabled = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
        !reduceMotion &&
        windowInfo.isCrossWindowBlurEnabled
    return remember(
        usePlatformDefaultWidth,
        blurBehindRadius,
        blurredScrimAlpha,
        fallbackScrimAlpha,
        windowShape,
        blurEnabled
    ) {
        DialogProperties(
            usePlatformDefaultWidth = usePlatformDefaultWidth,
            blurBehindRadius = if (blurEnabled) blurBehindRadius else Dp.Unspecified,
            scrimAlpha = if (blurEnabled) blurredScrimAlpha else fallbackScrimAlpha,
            windowShape = windowShape
        )
    }
}

/**
 * Full-screen pinch-to-zoom & pan native image viewer for Touhou portraits and gallery artwork.
 */
@Composable
fun FullscreenImageViewerDialog(
    image: GalleryImage,
    onDismiss: () -> Unit
) {
    var scale by remember { mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }
    val dialogProperties = rememberThbDialogProperties(
        usePlatformDefaultWidth = false,
        blurBehindRadius = 20.dp,
        blurredScrimAlpha = 0.65f,
        fallbackScrimAlpha = 0.85f
    )

    Dialog(
        onDismissRequest = onDismiss,
        properties = dialogProperties
    ) {
        val primaryUrl = image.fullUrl.ifBlank { image.thumbnailUrl }
        val fallbackUrl = image.thumbnailUrl.takeIf { it.isNotBlank() && it != primaryUrl }
        var useFallback by remember(image) { mutableStateOf(false) }
        val activeModel = if (useFallback && fallbackUrl != null) fallbackUrl else primaryUrl
        val isSvgImage = remember(image) {
            val cleanFull = image.fullUrl.substringBefore('?').lowercase()
            val cleanThumb = image.thumbnailUrl.substringBefore('?').lowercase()
            cleanFull.endsWith(".svg") || cleanThumb.endsWith(".svg") || cleanThumb.contains(".svg/")
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(if (isSvgImage) Color(0xF5F4F5F8) else Color(0xEE120F11))
                .pointerInput(Unit) {
                    detectTransformGestures { _, pan, zoom, _ ->
                        val newScale = (scale * zoom).coerceIn(1f, 5f)
                        scale = newScale
                        offset = if (newScale > 1f) {
                            offset + pan
                        } else {
                            Offset.Zero
                        }
                    }
                }
                .pointerInput(Unit) {
                    detectTapGestures(
                        onDoubleTap = {
                            if (scale > 1.2f) {
                                scale = 1f
                                offset = Offset.Zero
                            } else {
                                scale = 2.5f
                            }
                        }
                    )
                }
        ) {
            AsyncImage(
                model = activeModel,
                contentDescription = image.caption,
                contentScale = ContentScale.Fit,
                onError = {
                    if (!useFallback && fallbackUrl != null) {
                        useFallback = true
                    }
                },
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        scaleX = scale
                        scaleY = scale
                        translationX = offset.x
                        translationY = offset.y
                    }
            )

            IconButton(
                onClick = onDismiss,
                colors = IconButtonDefaults.iconButtonColors(
                    containerColor = Color.Black.copy(alpha = 0.55f),
                    contentColor = Color.White
                ),
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(top = 48.dp, end = 20.dp)
            ) {
                Icon(Icons.Rounded.Close, contentDescription = "关闭")
            }

            if (image.caption.isNotBlank()) {
                Surface(
                    color = Color.Black.copy(alpha = 0.65f),
                    shape = RoundedCornerShape(18.dp),
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(horizontal = 20.dp, vertical = 36.dp)
                ) {
                    Text(
                        text = image.caption,
                        style = MaterialTheme.typography.bodyMedium,
                        color = Color.White,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)
                    )
                }
            }
        }
    }
}
