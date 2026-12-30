package cc.thbwiki.reader.ui.components.editor

import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Category
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.LinkOff
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cc.thbwiki.reader.data.editor.EditorPreviewDiagnostics
import cc.thbwiki.reader.data.editor.PreviewResourceMetric
import cc.thbwiki.reader.data.editor.PreviewResourceWarningLevel
import cc.thbwiki.reader.ui.theme.LocalThbReduceMotion
import cc.thbwiki.reader.ui.theme.ThbCodeFontFamily

/**
 * Collapsible MD3E diagnostics card for Live Preview summarizing single-request `action=parse`
 * metadata: red links (`exists=false`), effective categories, and template/Lua limit report usage.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PreviewDiagnosticsCard(
    diagnostics: EditorPreviewDiagnostics,
    onRedLinkClick: (String) -> Unit,
    onCategoryClick: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    if (!diagnostics.hasDiagnostics) return

    val reduceMotion = LocalThbReduceMotion.current
    val hasResourceAlert = diagnostics.highestResourceLevel != PreviewResourceWarningLevel.NORMAL
    var expanded by remember(diagnostics) {
        mutableStateOf(hasResourceAlert)
    }

    val chevronRot by animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        animationSpec = if (reduceMotion) snap() else MaterialTheme.motionScheme.fastSpatialSpec(),
        label = "previewDiagnosticsChevron"
    )

    val colorScheme = MaterialTheme.colorScheme
    val borderColor = when (diagnostics.highestResourceLevel) {
        PreviewResourceWarningLevel.CRITICAL -> colorScheme.error.copy(alpha = 0.45f)
        PreviewResourceWarningLevel.WARNING -> colorScheme.tertiary.copy(alpha = 0.45f)
        PreviewResourceWarningLevel.NORMAL -> colorScheme.outlineVariant.copy(alpha = 0.6f)
    }

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = colorScheme.surfaceContainerLow,
        border = BorderStroke(0.75.dp, borderColor),
        modifier = modifier
            .fillMaxWidth()
            .animateContentSize(
                animationSpec = if (reduceMotion) snap() else MaterialTheme.motionScheme.defaultSpatialSpec()
            )
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            // Compact collapsible summary header
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(
                        role = Role.Button,
                        onClickLabel = if (expanded) "收起预览诊断" else "展开预览诊断"
                    ) { expanded = !expanded }
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = if (hasResourceAlert) Icons.Rounded.WarningAmber else Icons.Rounded.Speed,
                    contentDescription = null,
                    tint = when (diagnostics.highestResourceLevel) {
                        PreviewResourceWarningLevel.CRITICAL -> colorScheme.error
                        PreviewResourceWarningLevel.WARNING -> colorScheme.tertiary
                        PreviewResourceWarningLevel.NORMAL -> colorScheme.primary
                    },
                    modifier = Modifier.size(18.dp)
                )

                FlowRow(
                    modifier = Modifier.weight(1f),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    if (diagnostics.redLinks.isNotEmpty()) {
                        DiagnosticSummaryPill(
                            text = "红链 ${diagnostics.redLinks.size}",
                            container = colorScheme.errorContainer,
                            content = colorScheme.onErrorContainer
                        )
                    }
                    if (diagnostics.categories.isNotEmpty() || diagnostics.hiddenCategories.isNotEmpty()) {
                        DiagnosticSummaryPill(
                            text = "分类 ${diagnostics.categories.size}",
                            container = colorScheme.secondaryContainer,
                            content = colorScheme.onSecondaryContainer
                        )
                    }
                    if (diagnostics.resourceMetrics.isNotEmpty()) {
                        val (label, bg, fg) = when (diagnostics.highestResourceLevel) {
                            PreviewResourceWarningLevel.CRITICAL -> Triple(
                                "开销告急",
                                colorScheme.errorContainer,
                                colorScheme.onErrorContainer
                            )
                            PreviewResourceWarningLevel.WARNING -> Triple(
                                "开销偏高",
                                colorScheme.tertiaryContainer,
                                colorScheme.onTertiaryContainer
                            )
                            PreviewResourceWarningLevel.NORMAL -> Triple(
                                "解析正常",
                                colorScheme.surfaceContainerHigh,
                                colorScheme.onSurfaceVariant
                            )
                        }
                        DiagnosticSummaryPill(text = label, container = bg, content = fg)
                    }
                    diagnostics.appParseSummaryBadge?.let { badge ->
                        val (bg, fg) = when (diagnostics.highestAppParseLevel) {
                            PreviewResourceWarningLevel.CRITICAL ->
                                colorScheme.errorContainer to colorScheme.onErrorContainer
                            PreviewResourceWarningLevel.WARNING ->
                                colorScheme.tertiaryContainer to colorScheme.onTertiaryContainer
                            PreviewResourceWarningLevel.NORMAL ->
                                colorScheme.surfaceContainerHigh to colorScheme.onSurfaceVariant
                        }
                        DiagnosticSummaryPill(text = badge, container = bg, content = fg)
                    }
                }

                Icon(
                    imageVector = Icons.Rounded.ExpandMore,
                    contentDescription = if (expanded) "收起" else "展开",
                    tint = colorScheme.onSurfaceVariant,
                    modifier = Modifier
                        .size(20.dp)
                        .rotate(chevronRot)
                )
            }

            if (expanded) {
                HorizontalDivider(
                    thickness = 0.6.dp,
                    color = colorScheme.outlineVariant.copy(alpha = 0.5f)
                )
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    // 1. Red links section
                    if (diagnostics.redLinks.isNotEmpty()) {
                        DiagnosticSectionBlock(
                            icon = Icons.Rounded.LinkOff,
                            title = "红链（${diagnostics.redLinks.size}）",
                            tint = colorScheme.error
                        ) {
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                diagnostics.redLinks.take(24).forEach { target ->
                                    Surface(
                                        shape = CircleShape,
                                        color = colorScheme.errorContainer.copy(alpha = 0.78f),
                                        modifier = Modifier
                                            .clip(CircleShape)
                                            .clickable(role = Role.Button) { onRedLinkClick(target) }
                                    ) {
                                        Text(
                                            text = target,
                                            style = MaterialTheme.typography.labelSmall.copy(
                                                fontWeight = FontWeight.SemiBold
                                            ),
                                            color = colorScheme.onErrorContainer,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                        )
                                    }
                                }
                                if (diagnostics.redLinks.size > 24) {
                                    DiagnosticSummaryPill(
                                        text = "+${diagnostics.redLinks.size - 24}",
                                        container = colorScheme.surfaceContainerHigh,
                                        content = colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }

                    // 2. Effective categories section
                    if (diagnostics.categories.isNotEmpty() || diagnostics.hiddenCategories.isNotEmpty()) {
                        val catTitle = buildString {
                            append("生效分类（${diagnostics.categories.size}）")
                            if (diagnostics.hiddenCategories.isNotEmpty()) {
                                append(" · 隐藏 ${diagnostics.hiddenCategories.size}")
                            }
                        }
                        DiagnosticSectionBlock(
                            icon = Icons.Rounded.Category,
                            title = catTitle,
                            tint = colorScheme.primary
                        ) {
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                diagnostics.categories.take(24).forEach { cat ->
                                    Surface(
                                        shape = CircleShape,
                                        color = colorScheme.secondaryContainer.copy(alpha = 0.78f),
                                        modifier = Modifier
                                            .clip(CircleShape)
                                            .clickable(role = Role.Button) { onCategoryClick(cat) }
                                    ) {
                                        Text(
                                            text = cat,
                                            style = MaterialTheme.typography.labelSmall.copy(
                                                fontWeight = FontWeight.Medium
                                            ),
                                            color = colorScheme.onSecondaryContainer,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                        )
                                    }
                                }
                                if (diagnostics.categories.isEmpty() && diagnostics.hiddenCategories.isNotEmpty()) {
                                    diagnostics.hiddenCategories.take(8).forEach { cat ->
                                        DiagnosticSummaryPill(
                                            text = cat,
                                            container = colorScheme.surfaceContainerHigh,
                                            content = colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // 3. Template expansion & Lua resource metrics
                    if (diagnostics.resourceMetrics.isNotEmpty()) {
                        DiagnosticSectionBlock(
                            icon = Icons.Rounded.Speed,
                            title = "模板与 Lua 开销",
                            tint = when (diagnostics.highestResourceLevel) {
                                PreviewResourceWarningLevel.CRITICAL -> colorScheme.error
                                PreviewResourceWarningLevel.WARNING -> colorScheme.tertiary
                                PreviewResourceWarningLevel.NORMAL -> colorScheme.onSurfaceVariant
                            }
                        ) {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                diagnostics.resourceMetrics.forEach { metric ->
                                    PreviewLimitMetricRow(metric = metric)
                                }
                            }
                        }
                    }

                    // 4. App-side native parser performance & UI capability metrics
                    if (diagnostics.appParseMetrics.isNotEmpty()) {
                        if (diagnostics.resourceMetrics.isNotEmpty()) {
                            HorizontalDivider(
                                thickness = 0.5.dp,
                                color = colorScheme.outlineVariant.copy(alpha = 0.45f)
                            )
                        }
                        DiagnosticSectionBlock(
                            icon = Icons.Rounded.Memory,
                            title = "应用解析性能",
                            tint = when (diagnostics.highestAppParseLevel) {
                                PreviewResourceWarningLevel.CRITICAL -> colorScheme.error
                                PreviewResourceWarningLevel.WARNING -> colorScheme.tertiary
                                PreviewResourceWarningLevel.NORMAL -> colorScheme.primary
                            }
                        ) {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                diagnostics.appParseMetrics.forEach { metric ->
                                    PreviewLimitMetricRow(metric = metric)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DiagnosticSectionBlock(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    tint: Color,
    content: @Composable () -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = tint,
                modifier = Modifier.size(15.dp)
            )
            Text(
                text = title,
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                color = MaterialTheme.colorScheme.onSurface
            )
        }
        content()
    }
}

@Composable
private fun DiagnosticSummaryPill(
    text: String,
    container: Color,
    content: Color
) {
    Surface(
        shape = CircleShape,
        color = container
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall.copy(
                fontWeight = FontWeight.Bold,
                fontSize = 11.sp
            ),
            color = content,
            maxLines = 1,
            softWrap = false,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
        )
    }
}

@Composable
private fun PreviewLimitMetricRow(
    metric: PreviewResourceMetric
) {
    val colorScheme = MaterialTheme.colorScheme
    val barColor = when (metric.level) {
        PreviewResourceWarningLevel.CRITICAL -> colorScheme.error
        PreviewResourceWarningLevel.WARNING -> colorScheme.tertiary
        PreviewResourceWarningLevel.NORMAL -> colorScheme.primary
    }
    val valueColor = when (metric.level) {
        PreviewResourceWarningLevel.CRITICAL -> colorScheme.error
        PreviewResourceWarningLevel.WARNING -> colorScheme.tertiary
        PreviewResourceWarningLevel.NORMAL -> colorScheme.onSurfaceVariant
    }

    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = metric.label,
                style = MaterialTheme.typography.labelSmall,
                color = colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Text(
                text = metric.valueText,
                style = MaterialTheme.typography.labelSmall.copy(
                    fontFamily = ThbCodeFontFamily,
                    fontWeight = if (metric.level != PreviewResourceWarningLevel.NORMAL) {
                        FontWeight.Bold
                    } else {
                        FontWeight.Medium
                    }
                ),
                color = valueColor,
                maxLines = 1,
                softWrap = false
            )
        }
        metric.usageRatio?.let { ratio ->
            val clamped = ratio.coerceIn(0f, 1f)
            LinearProgressIndicator(
                progress = { clamped },
                color = barColor,
                trackColor = colorScheme.surfaceContainerHighest,
                strokeCap = StrokeCap.Round,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(5.dp)
                    .clip(CircleShape)
            )
        }
    }
}
