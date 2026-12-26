package cc.thbwiki.reader.ui.components.templates

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.snap
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.layoutId
import androidx.compose.ui.unit.Constraints
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cc.thbwiki.reader.data.model.IndentedLine
import cc.thbwiki.reader.data.model.TranslationRow
import cc.thbwiki.reader.data.model.TranslationRowKind
import cc.thbwiki.reader.data.model.WikiBlock
import cc.thbwiki.reader.ui.components.WikiConnectedModeGroup
import cc.thbwiki.reader.ui.components.WikiRichText
import cc.thbwiki.reader.ui.theme.LocalThbReduceMotion

/**
 * Material 3 Expressive renderer for THBWiki's TranslationTable template
 * (`table.tt-table` and section-parsed raw `ja`/`zh`/`char`/`xx` + `<dl><dd>` form).
 *
 * Renders side-by-side bilingual poetry/prose with faithful `indentEm` indentation,
 * dialogue rows with a dedicated speaker column, clickable wiki links & footnotes,
 * and a compact `对照 / 中文 / 日文` view switcher.
 */
@Composable
fun TranslationTableCard(
    table: WikiBlock.TranslationTable,
    fontScale: Float,
    revealedHeimuIds: Set<String>,
    onToggleHeimu: (String) -> Unit,
    onWikiLinkClick: (String) -> Unit,
    onRedLinkClick: (String) -> Unit,
    onExternalLinkClick: (String) -> Unit,
    onFootnoteClick: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    if (table.rows.isEmpty()) return

    val hasJa = table.rows.any { it.rowKind != TranslationRowKind.STATUS && it.jaLines.isNotEmpty() }
    val hasZh = table.rows.any { it.rowKind != TranslationRowKind.STATUS && it.zhLines.isNotEmpty() }
    val hasBoth = hasJa && hasZh
    // 0 = 中日对照, 1 = 仅中文, 2 = 仅日文
    var displayMode by rememberSaveable { mutableIntStateOf(0) }
    val effectiveMode = when {
        hasBoth -> displayMode
        hasZh -> 1
        else -> 2
    }

    val reduceMotion = LocalThbReduceMotion.current

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
        border = BorderStroke(
            width = 0.75.dp,
            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.58f)
        )
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .animateContentSize(
                    animationSpec = if (reduceMotion) snap() else MaterialTheme.motionScheme.defaultSpatialSpec()
                )
        ) {
            if (hasBoth) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(MaterialTheme.colorScheme.surfaceContainerLow)
                        .padding(horizontal = 12.dp, vertical = 7.dp),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    WikiConnectedModeGroup(
                        options = listOf("对照", "中文", "日文"),
                        selectedIndex = effectiveMode,
                        onSelect = { displayMode = it },
                        compact = true
                    )
                }
                HorizontalDivider(
                    thickness = 0.75.dp,
                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
                )
            }

            val effectsSpec = MaterialTheme.motionScheme.fastEffectsSpec<Float>()
            val sizeSpec = MaterialTheme.motionScheme.defaultSpatialSpec<IntSize>()

            AnimatedContent(
                targetState = effectiveMode,
                transitionSpec = {
                    if (reduceMotion) {
                        fadeIn(snap()) togetherWith fadeOut(snap())
                    } else {
                        (fadeIn(effectsSpec) togetherWith fadeOut(effectsSpec)).using(
                            SizeTransform(clip = false) { _, _ -> sizeSpec }
                        )
                    }
                },
                label = "translationTableMode"
            ) { currentMode ->
                Column(modifier = Modifier.fillMaxWidth()) {
                    table.rows.forEachIndexed { rowIdx, row ->
                        if (rowIdx > 0) {
                            HorizontalDivider(
                                thickness = 0.75.dp,
                                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.48f)
                            )
                        }
                        TranslationRowView(
                            row = row,
                            displayMode = currentMode,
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

@Composable
private fun TranslationRowView(
    row: TranslationRow,
    displayMode: Int,
    fontScale: Float,
    revealedHeimuIds: Set<String>,
    onToggleHeimu: (String) -> Unit,
    onWikiLinkClick: (String) -> Unit,
    onRedLinkClick: (String) -> Unit,
    onExternalLinkClick: (String) -> Unit,
    onFootnoteClick: (String) -> Unit
) {
    when (row.rowKind) {
        TranslationRowKind.BGM -> {
            TranslationBgmRow(
                row = row,
                displayMode = displayMode,
                fontScale = fontScale,
                revealedHeimuIds = revealedHeimuIds,
                onToggleHeimu = onToggleHeimu,
                onWikiLinkClick = onWikiLinkClick,
                onRedLinkClick = onRedLinkClick,
                onExternalLinkClick = onExternalLinkClick,
                onFootnoteClick = onFootnoteClick
            )
            return
        }

        TranslationRowKind.STATUS -> {
            TranslationStatusRow(
                row = row,
                fontScale = fontScale,
                revealedHeimuIds = revealedHeimuIds,
                onToggleHeimu = onToggleHeimu,
                onWikiLinkClick = onWikiLinkClick,
                onRedLinkClick = onRedLinkClick,
                onExternalLinkClick = onExternalLinkClick,
                onFootnoteClick = onFootnoteClick
            )
            return
        }

        TranslationRowKind.HEADER_WHITE -> {
            TranslationWhiteHeaderRow(
                row = row,
                displayMode = displayMode,
                fontScale = fontScale,
                revealedHeimuIds = revealedHeimuIds,
                onToggleHeimu = onToggleHeimu,
                onWikiLinkClick = onWikiLinkClick,
                onRedLinkClick = onRedLinkClick,
                onExternalLinkClick = onExternalLinkClick,
                onFootnoteClick = onFootnoteClick
            )
            return
        }

        TranslationRowKind.REMARK, TranslationRowKind.NARRATOR -> {
            TranslationNarrationRow(
                row = row,
                displayMode = displayMode,
                fontScale = fontScale,
                revealedHeimuIds = revealedHeimuIds,
                onToggleHeimu = onToggleHeimu,
                onWikiLinkClick = onWikiLinkClick,
                onRedLinkClick = onRedLinkClick,
                onExternalLinkClick = onExternalLinkClick,
                onFootnoteClick = onFootnoteClick
            )
            return
        }

        else -> Unit
    }

    val hasSpeaker = row.speakerSpans.isNotEmpty()
    val sideBySide = displayMode == 0 && row.jaLines.isNotEmpty() && row.zhLines.isNotEmpty()
    val rowBg = when (row.rowKind) {
        TranslationRowKind.CHARACTER_NAME -> MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.28f)
        else -> MaterialTheme.colorScheme.surfaceContainerLowest
    }
    val speakerBg = if (row.isEmphasis) {
        MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.52f)
    } else {
        MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.72f)
    }

    val speakerDividerColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)
    val midDividerColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)

    // Custom single-pass layout measures speaker & content columns first, then sizes decorative
    // speaker backdrop and vertical hairlines to exact row height with zero IntrinsicSize queries.
    Layout(
        content = {
            if (hasSpeaker) {
                Box(
                    modifier = Modifier
                        .layoutId("speaker_bg")
                        .background(speakerBg)
                )
                Box(
                    modifier = Modifier
                        .layoutId("speaker_content")
                        .widthIn(min = 52.dp, max = 82.dp)
                        .padding(horizontal = 8.dp, vertical = 10.dp),
                    contentAlignment = Alignment.Center
                ) {
                    WikiRichText(
                        spans = row.speakerSpans,
                        style = MaterialTheme.typography.labelLarge.copy(
                            fontWeight = FontWeight.Bold,
                            textAlign = TextAlign.Center,
                            color = if (row.isEmphasis) {
                                MaterialTheme.colorScheme.onErrorContainer
                            } else {
                                MaterialTheme.colorScheme.onSurface
                            }
                        ),
                        fontScale = fontScale * 0.94f,
                        revealedHeimuIds = revealedHeimuIds,
                        onToggleHeimu = onToggleHeimu,
                        onWikiLinkClick = onWikiLinkClick,
                        onRedLinkClick = onRedLinkClick,
                        onExternalLinkClick = onExternalLinkClick,
                        onFootnoteClick = onFootnoteClick
                    )
                }
                Box(
                    modifier = Modifier
                        .layoutId("speaker_divider")
                        .background(speakerDividerColor)
                )
            }

            if (sideBySide) {
                val indentUnitDp = if (hasSpeaker) 10f else 11f
                val maxIndentDp = if (hasSpeaker) 56f else 72f
                IndentedLinesColumn(
                    lines = row.jaLines,
                    isHeading = row.isHeading,
                    isJapanese = true,
                    indentUnitDp = indentUnitDp,
                    maxIndentDp = maxIndentDp,
                    fontScale = fontScale * 0.92f,
                    revealedHeimuIds = revealedHeimuIds,
                    onToggleHeimu = onToggleHeimu,
                    onWikiLinkClick = onWikiLinkClick,
                    onRedLinkClick = onRedLinkClick,
                    onExternalLinkClick = onExternalLinkClick,
                    onFootnoteClick = onFootnoteClick,
                    modifier = Modifier
                        .layoutId("col_left")
                        .padding(horizontal = 10.dp, vertical = 10.dp)
                )
                Box(
                    modifier = Modifier
                        .layoutId("mid_divider")
                        .background(midDividerColor)
                )
                IndentedLinesColumn(
                    lines = row.zhLines,
                    isHeading = row.isHeading,
                    isJapanese = false,
                    indentUnitDp = indentUnitDp,
                    maxIndentDp = maxIndentDp,
                    fontScale = fontScale * 0.94f,
                    revealedHeimuIds = revealedHeimuIds,
                    onToggleHeimu = onToggleHeimu,
                    onWikiLinkClick = onWikiLinkClick,
                    onRedLinkClick = onRedLinkClick,
                    onExternalLinkClick = onExternalLinkClick,
                    onFootnoteClick = onFootnoteClick,
                    modifier = Modifier
                        .layoutId("col_right")
                        .padding(horizontal = 10.dp, vertical = 10.dp)
                )
            } else {
                val showJa = displayMode == 2 || (displayMode == 0 && row.zhLines.isEmpty())
                val lines = if (showJa) row.jaLines else row.zhLines
                IndentedLinesColumn(
                    lines = lines,
                    isHeading = row.isHeading,
                    isJapanese = showJa,
                    indentUnitDp = 15f,
                    maxIndentDp = 110f,
                    fontScale = fontScale,
                    revealedHeimuIds = revealedHeimuIds,
                    onToggleHeimu = onToggleHeimu,
                    onWikiLinkClick = onWikiLinkClick,
                    onRedLinkClick = onRedLinkClick,
                    onExternalLinkClick = onExternalLinkClick,
                    onFootnoteClick = onFootnoteClick,
                    modifier = Modifier
                        .layoutId("col_single")
                        .padding(horizontal = 14.dp, vertical = 11.dp)
                )
            }
        },
        modifier = Modifier
            .fillMaxWidth()
            .background(rowBg)
    ) { measurables, constraints ->
        val dividerW = 0.75.dp.roundToPx().coerceAtLeast(1)
        val totalW = if (constraints.hasBoundedWidth) constraints.maxWidth else constraints.minWidth
        val loose = constraints.copy(minWidth = 0, minHeight = 0)

        val speakerContentM = measurables.firstOrNull { it.layoutId == "speaker_content" }
        val speakerBgM = measurables.firstOrNull { it.layoutId == "speaker_bg" }
        val speakerDivM = measurables.firstOrNull { it.layoutId == "speaker_divider" }
        val leftM = measurables.firstOrNull { it.layoutId == "col_left" }
        val midDivM = measurables.firstOrNull { it.layoutId == "mid_divider" }
        val rightM = measurables.firstOrNull { it.layoutId == "col_right" }
        val singleM = measurables.firstOrNull { it.layoutId == "col_single" }

        val speakerPlaceable = speakerContentM?.measure(
            loose.copy(maxWidth = 82.dp.roundToPx().coerceAtMost(totalW.coerceAtLeast(0)))
        )
        val speakerW = speakerPlaceable?.width ?: 0
        val speakerDivW = if (speakerPlaceable != null) dividerW else 0
        val bodyAvailW = (totalW - speakerW - speakerDivW).coerceAtLeast(0)

        val leftPlaceable: androidx.compose.ui.layout.Placeable?
        val rightPlaceable: androidx.compose.ui.layout.Placeable?
        val singlePlaceable: androidx.compose.ui.layout.Placeable?

        if (leftM != null && rightM != null) {
            val halfW = ((bodyAvailW - dividerW) / 2).coerceAtLeast(0)
            val rightW = (bodyAvailW - dividerW - halfW).coerceAtLeast(0)
            leftPlaceable = leftM.measure(Constraints(minWidth = halfW, maxWidth = halfW, minHeight = 0, maxHeight = constraints.maxHeight))
            rightPlaceable = rightM.measure(Constraints(minWidth = rightW, maxWidth = rightW, minHeight = 0, maxHeight = constraints.maxHeight))
            singlePlaceable = null
        } else {
            leftPlaceable = null
            rightPlaceable = null
            singlePlaceable = singleM?.measure(Constraints(minWidth = bodyAvailW, maxWidth = bodyAvailW, minHeight = 0, maxHeight = constraints.maxHeight))
        }

        val rowHeight = maxOf(
            speakerPlaceable?.height ?: 0,
            leftPlaceable?.height ?: 0,
            rightPlaceable?.height ?: 0,
            singlePlaceable?.height ?: 0
        )

        val speakerBgPlaceable = speakerBgM?.measure(Constraints.fixed(speakerW, rowHeight))
        val speakerDivPlaceable = speakerDivM?.measure(Constraints.fixed(speakerDivW, rowHeight))
        val midDivPlaceable = if (leftPlaceable != null && rightPlaceable != null) {
            midDivM?.measure(Constraints.fixed(dividerW, rowHeight))
        } else {
            null
        }

        layout(totalW, rowHeight) {
            var x = 0
            speakerBgPlaceable?.placeRelative(0, 0)
            speakerPlaceable?.placeRelative(0, ((rowHeight - speakerPlaceable.height) / 2).coerceAtLeast(0))
            x += speakerW
            speakerDivPlaceable?.placeRelative(x, 0)
            x += speakerDivW
            if (leftPlaceable != null && rightPlaceable != null) {
                leftPlaceable.placeRelative(x, 0)
                x += leftPlaceable.width
                midDivPlaceable?.placeRelative(x, 0)
                x += dividerW
                rightPlaceable.placeRelative(x, 0)
            } else {
                singlePlaceable?.placeRelative(x, 0)
            }
        }
    }
}

@Composable
private fun TranslationBgmRow(
    row: TranslationRow,
    displayMode: Int,
    fontScale: Float,
    revealedHeimuIds: Set<String>,
    onToggleHeimu: (String) -> Unit,
    onWikiLinkClick: (String) -> Unit,
    onRedLinkClick: (String) -> Unit,
    onExternalLinkClick: (String) -> Unit,
    onFootnoteClick: (String) -> Unit
) {
    val lines = when {
        displayMode == 2 && row.jaLines.isNotEmpty() -> row.jaLines
        row.zhLines.isNotEmpty() -> row.zhLines
        else -> row.jaLines
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.42f))
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Surface(
            shape = CircleShape,
            color = MaterialTheme.colorScheme.tertiaryContainer
        ) {
            Box(
                modifier = Modifier.size(22.dp),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.MusicNote,
                    contentDescription = "背景音乐",
                    tint = MaterialTheme.colorScheme.onTertiaryContainer,
                    modifier = Modifier.size(13.dp)
                )
            }
        }
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            lines.forEach { line ->
                WikiRichText(
                    spans = line.spans,
                    style = MaterialTheme.typography.labelMedium.copy(
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onTertiaryContainer
                    ),
                    fontScale = fontScale * 0.96f,
                    revealedHeimuIds = revealedHeimuIds,
                    onToggleHeimu = onToggleHeimu,
                    onWikiLinkClick = onWikiLinkClick,
                    onRedLinkClick = onRedLinkClick,
                    onExternalLinkClick = onExternalLinkClick,
                    onFootnoteClick = onFootnoteClick
                )
            }
            if (displayMode == 0 && row.jaLines.isNotEmpty() && row.zhLines.isNotEmpty() && lines !== row.jaLines) {
                row.jaLines.forEach { line ->
                    WikiRichText(
                        spans = line.spans,
                        style = MaterialTheme.typography.labelSmall.copy(
                            color = MaterialTheme.colorScheme.onTertiaryContainer.copy(alpha = 0.78f)
                        ),
                        fontScale = fontScale * 0.9f,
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

@Composable
private fun TranslationWhiteHeaderRow(
    row: TranslationRow,
    displayMode: Int,
    fontScale: Float,
    revealedHeimuIds: Set<String>,
    onToggleHeimu: (String) -> Unit,
    onWikiLinkClick: (String) -> Unit,
    onRedLinkClick: (String) -> Unit,
    onExternalLinkClick: (String) -> Unit,
    onFootnoteClick: (String) -> Unit
) {
    val sideBySide = displayMode == 0 && row.jaLines.isNotEmpty() && row.zhLines.isNotEmpty()
    val accentBarColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.72f)
    val midDividerColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.24f))
            .drawBehind {
                val accentW = 3.5.dp.toPx()
                drawRect(
                    color = accentBarColor,
                    topLeft = Offset.Zero,
                    size = Size(accentW, size.height)
                )
                if (sideBySide) {
                    val dividerX = accentW + (size.width - accentW) * 0.5f
                    drawLine(
                        color = midDividerColor,
                        start = Offset(dividerX, 0f),
                        end = Offset(dividerX, size.height),
                        strokeWidth = 0.75.dp.toPx()
                    )
                }
            }
            .padding(start = 3.5.dp)
    ) {
        if (sideBySide) {
            IndentedLinesColumn(
                lines = row.jaLines,
                isHeading = true,
                isJapanese = true,
                indentUnitDp = 10f,
                maxIndentDp = 56f,
                fontScale = fontScale * 0.94f,
                revealedHeimuIds = revealedHeimuIds,
                onToggleHeimu = onToggleHeimu,
                onWikiLinkClick = onWikiLinkClick,
                onRedLinkClick = onRedLinkClick,
                onExternalLinkClick = onExternalLinkClick,
                onFootnoteClick = onFootnoteClick,
                modifier = Modifier
                    .weight(1f)
                    .padding(horizontal = 12.dp, vertical = 9.dp)
            )
            IndentedLinesColumn(
                lines = row.zhLines,
                isHeading = true,
                isJapanese = false,
                indentUnitDp = 10f,
                maxIndentDp = 56f,
                fontScale = fontScale * 0.96f,
                revealedHeimuIds = revealedHeimuIds,
                onToggleHeimu = onToggleHeimu,
                onWikiLinkClick = onWikiLinkClick,
                onRedLinkClick = onRedLinkClick,
                onExternalLinkClick = onExternalLinkClick,
                onFootnoteClick = onFootnoteClick,
                modifier = Modifier
                    .weight(1f)
                    .padding(horizontal = 12.dp, vertical = 9.dp)
            )
        } else {
            val showJa = displayMode == 2 || (displayMode == 0 && row.zhLines.isEmpty())
            val lines = if (showJa) row.jaLines else row.zhLines
            IndentedLinesColumn(
                lines = lines,
                isHeading = true,
                isJapanese = showJa,
                indentUnitDp = 12f,
                maxIndentDp = 72f,
                fontScale = fontScale,
                revealedHeimuIds = revealedHeimuIds,
                onToggleHeimu = onToggleHeimu,
                onWikiLinkClick = onWikiLinkClick,
                onRedLinkClick = onRedLinkClick,
                onExternalLinkClick = onExternalLinkClick,
                onFootnoteClick = onFootnoteClick,
                modifier = Modifier
                    .weight(1f)
                    .padding(horizontal = 14.dp, vertical = 9.dp)
            )
        }
    }
}

@Composable
private fun TranslationStatusRow(
    row: TranslationRow,
    fontScale: Float,
    revealedHeimuIds: Set<String>,
    onToggleHeimu: (String) -> Unit,
    onWikiLinkClick: (String) -> Unit,
    onRedLinkClick: (String) -> Unit,
    onExternalLinkClick: (String) -> Unit,
    onFootnoteClick: (String) -> Unit
) {
    val lines = row.zhLines.ifEmpty { row.jaLines }
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.85f))
            .padding(horizontal = 12.dp, vertical = 7.dp),
        contentAlignment = Alignment.Center
    ) {
        Surface(
            shape = CircleShape,
            color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.85f)
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                lines.forEach { line ->
                    WikiRichText(
                        spans = line.spans,
                        style = MaterialTheme.typography.labelMedium.copy(
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center
                        ),
                        fontScale = fontScale * 0.94f,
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

@Composable
private fun TranslationNarrationRow(
    row: TranslationRow,
    displayMode: Int,
    fontScale: Float,
    revealedHeimuIds: Set<String>,
    onToggleHeimu: (String) -> Unit,
    onWikiLinkClick: (String) -> Unit,
    onRedLinkClick: (String) -> Unit,
    onExternalLinkClick: (String) -> Unit,
    onFootnoteClick: (String) -> Unit
) {
    val sideBySide = displayMode == 0 && row.jaLines.isNotEmpty() && row.zhLines.isNotEmpty()
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.62f))
    ) {
        if (row.speakerSpans.isNotEmpty()) {
            Box(modifier = Modifier.padding(start = 12.dp, end = 12.dp, top = 8.dp)) {
                WikiRichText(
                    spans = row.speakerSpans,
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary
                    ),
                    fontScale = fontScale * 0.94f,
                    revealedHeimuIds = revealedHeimuIds,
                    onToggleHeimu = onToggleHeimu,
                    onWikiLinkClick = onWikiLinkClick,
                    onRedLinkClick = onRedLinkClick,
                    onExternalLinkClick = onExternalLinkClick,
                    onFootnoteClick = onFootnoteClick
                )
            }
        }
        val midDividerColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .then(
                    if (sideBySide) {
                        Modifier.drawBehind {
                            val dividerX = size.width * 0.5f
                            drawLine(
                                color = midDividerColor,
                                start = Offset(dividerX, 0f),
                                end = Offset(dividerX, size.height),
                                strokeWidth = 0.75.dp.toPx()
                            )
                        }
                    } else {
                        Modifier
                    }
                )
        ) {
            if (sideBySide) {
                IndentedLinesColumn(
                    lines = row.jaLines,
                    isHeading = false,
                    isJapanese = true,
                    isNarration = true,
                    indentUnitDp = 10f,
                    maxIndentDp = 56f,
                    fontScale = fontScale * 0.91f,
                    revealedHeimuIds = revealedHeimuIds,
                    onToggleHeimu = onToggleHeimu,
                    onWikiLinkClick = onWikiLinkClick,
                    onRedLinkClick = onRedLinkClick,
                    onExternalLinkClick = onExternalLinkClick,
                    onFootnoteClick = onFootnoteClick,
                    modifier = Modifier
                        .weight(1f)
                        .padding(horizontal = 12.dp, vertical = 9.dp)
                )
                IndentedLinesColumn(
                    lines = row.zhLines,
                    isHeading = false,
                    isJapanese = false,
                    isNarration = true,
                    indentUnitDp = 10f,
                    maxIndentDp = 56f,
                    fontScale = fontScale * 0.93f,
                    revealedHeimuIds = revealedHeimuIds,
                    onToggleHeimu = onToggleHeimu,
                    onWikiLinkClick = onWikiLinkClick,
                    onRedLinkClick = onRedLinkClick,
                    onExternalLinkClick = onExternalLinkClick,
                    onFootnoteClick = onFootnoteClick,
                    modifier = Modifier
                        .weight(1f)
                        .padding(horizontal = 12.dp, vertical = 9.dp)
                )
            } else {
                val showJa = displayMode == 2 || (displayMode == 0 && row.zhLines.isEmpty())
                val lines = if (showJa) row.jaLines else row.zhLines
                IndentedLinesColumn(
                    lines = lines,
                    isHeading = false,
                    isJapanese = showJa,
                    isNarration = true,
                    indentUnitDp = 14f,
                    maxIndentDp = 96f,
                    fontScale = fontScale * 0.96f,
                    revealedHeimuIds = revealedHeimuIds,
                    onToggleHeimu = onToggleHeimu,
                    onWikiLinkClick = onWikiLinkClick,
                    onRedLinkClick = onRedLinkClick,
                    onExternalLinkClick = onExternalLinkClick,
                    onFootnoteClick = onFootnoteClick,
                    modifier = Modifier
                        .weight(1f)
                        .padding(horizontal = 14.dp, vertical = 10.dp)
                )
            }
        }
    }
}

@Composable
private fun IndentedLinesColumn(
    lines: List<IndentedLine>,
    isHeading: Boolean,
    isJapanese: Boolean,
    indentUnitDp: Float,
    maxIndentDp: Float,
    fontScale: Float,
    revealedHeimuIds: Set<String>,
    onToggleHeimu: (String) -> Unit,
    onWikiLinkClick: (String) -> Unit,
    onRedLinkClick: (String) -> Unit,
    onExternalLinkClick: (String) -> Unit,
    onFootnoteClick: (String) -> Unit,
    modifier: Modifier = Modifier,
    isNarration: Boolean = false
) {
    val textStyle = when {
        isHeading -> MaterialTheme.typography.titleSmall.copy(
            fontWeight = FontWeight.Bold,
            lineHeight = 22.sp
        )
        isNarration -> MaterialTheme.typography.bodyMedium.copy(
            fontStyle = FontStyle.Italic,
            lineHeight = 21.sp
        )
        else -> MaterialTheme.typography.bodyMedium.copy(
            lineHeight = 22.sp
        )
    }
    val textColor = when {
        isNarration -> MaterialTheme.colorScheme.onSurfaceVariant
        isJapanese && !isHeading -> MaterialTheme.colorScheme.onSurface.copy(alpha = 0.86f)
        else -> MaterialTheme.colorScheme.onSurface
    }

    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        lines.forEach { line ->
            val startPad = (line.indentEm * indentUnitDp * fontScale)
                .coerceIn(0f, maxIndentDp)
                .dp
            WikiRichText(
                spans = line.spans,
                style = textStyle.copy(color = textColor),
                fontScale = fontScale,
                revealedHeimuIds = revealedHeimuIds,
                onToggleHeimu = onToggleHeimu,
                onWikiLinkClick = onWikiLinkClick,
                onRedLinkClick = onRedLinkClick,
                onExternalLinkClick = onExternalLinkClick,
                onFootnoteClick = onFootnoteClick,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = startPad)
            )
        }
    }
}
