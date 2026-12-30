package cc.thbwiki.reader.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cc.thbwiki.reader.data.template.InspectedTemplateParam
import cc.thbwiki.reader.data.template.ParamDependencyChildItem
import cc.thbwiki.reader.data.template.ParamDependencyKind
import cc.thbwiki.reader.data.template.ParamTreeEntry
import cc.thbwiki.reader.data.template.TemplateInferenceConfidence
import cc.thbwiki.reader.data.template.TemplateParamNecessity
import cc.thbwiki.reader.data.template.TemplateParamTypeHint
import cc.thbwiki.reader.ui.screens.special.SpecialTonalBadge
import kotlin.math.min
import cc.thbwiki.reader.ui.theme.ThbCodeFontFamily

internal enum class ParamBadgeTone {
    PRIMARY, SECONDARY, TERTIARY, ERROR, ERROR_MUTED, NEUTRAL;

    @Composable
    fun colors(): Pair<Color, Color> = when (this) {
        PRIMARY -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.88f) to MaterialTheme.colorScheme.onPrimaryContainer
        SECONDARY -> MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.88f) to MaterialTheme.colorScheme.onSecondaryContainer
        TERTIARY -> MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.88f) to MaterialTheme.colorScheme.onTertiaryContainer
        ERROR -> MaterialTheme.colorScheme.errorContainer to MaterialTheme.colorScheme.onErrorContainer
        ERROR_MUTED -> MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.58f) to MaterialTheme.colorScheme.onErrorContainer
        NEUTRAL -> MaterialTheme.colorScheme.surfaceContainerHigh to MaterialTheme.colorScheme.onSurfaceVariant
    }
}

private data class ParamBadgeSpec(val text: String, val tone: ParamBadgeTone)

internal fun isParamDeprecated(param: InspectedTemplateParam): Boolean =
    param.isDeprecated || param.necessity == TemplateParamNecessity.DEPRECATED

internal fun groupDeprecationState(members: List<InspectedTemplateParam>): Pair<Boolean, Boolean> {
    if (members.isEmpty()) return false to false
    val deprecatedCount = members.count(::isParamDeprecated)
    val allDeprecated = deprecatedCount == members.size
    val partialDeprecated = deprecatedCount > 0 && !allDeprecated
    return allDeprecated to partialDeprecated
}

internal fun parseParamHexColor(raw: String?): Color? {
    val hex = raw?.trim()?.removePrefix("#") ?: return null
    val argbLong = when (hex.length) {
        3 -> {
            val r = hex[0].digitToIntOrNull(16) ?: return null
            val g = hex[1].digitToIntOrNull(16) ?: return null
            val b = hex[2].digitToIntOrNull(16) ?: return null
            (0xFFL shl 24) or ((r * 17L) shl 16) or ((g * 17L) shl 8) or (b * 17L)
        }
        6 -> {
            val rgb = hex.toLongOrNull(16) ?: return null
            0xFF000000L or rgb
        }
        8 -> hex.toLongOrNull(16) ?: return null
        else -> return null
    }
    return Color(argbLong.toInt())
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun TemplateParamSemanticBadges(
    param: InspectedTemplateParam,
    isClusterRoot: Boolean = false,
    suppressConditionalBadge: Boolean = false
) {
    val badges = remember(param, isClusterRoot, suppressConditionalBadge) {
        buildList {
            when (param.necessity) {
                TemplateParamNecessity.REQUIRED -> add(ParamBadgeSpec("必填", ParamBadgeTone.ERROR))
                TemplateParamNecessity.SUGGESTED -> add(ParamBadgeSpec("推荐", ParamBadgeTone.TERTIARY))
                TemplateParamNecessity.DEPRECATED -> add(ParamBadgeSpec("废弃", ParamBadgeTone.ERROR_MUTED))
                TemplateParamNecessity.CONDITIONAL -> {
                    if (!suppressConditionalBadge) {
                        add(
                            ParamBadgeSpec(
                                text = if (isClusterRoot) "条件开关" else "条件",
                                tone = ParamBadgeTone.SECONDARY
                            )
                        )
                    }
                }
                TemplateParamNecessity.OPTIONAL -> add(ParamBadgeSpec("可选", ParamBadgeTone.NEUTRAL))
            }
            if (param.isPositional) add(ParamBadgeSpec("位置", ParamBadgeTone.PRIMARY))
            if (param.isDynamicKey) {
                add(ParamBadgeSpec("动态键", ParamBadgeTone.TERTIARY))
            } else if (param.isDynamicExpanded) {
                add(ParamBadgeSpec("动态展开", ParamBadgeTone.TERTIARY))
            }
            if (param.isLuaSourced) add(ParamBadgeSpec("Lua", ParamBadgeTone.PRIMARY))
            if (param.enumValues.isNotEmpty()) add(ParamBadgeSpec("枚举", ParamBadgeTone.SECONDARY))
            if (param.isList) add(ParamBadgeSpec("列表", ParamBadgeTone.NEUTRAL))
            if (param.hasSmw) add(ParamBadgeSpec("SMW", ParamBadgeTone.SECONDARY))
            if (param.usesPageVariable) add(ParamBadgeSpec("页面变量", ParamBadgeTone.TERTIARY))
        }
    }

    val swatchColor = remember(param.defaultValue, param.typeHints) {
        if (TemplateParamTypeHint.COLOR in param.typeHints) {
            parseParamHexColor(param.defaultValue)
        } else {
            null
        }
    }

    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.End),
        verticalArrangement = Arrangement.spacedBy(4.dp),
        itemVerticalAlignment = Alignment.CenterVertically
    ) {
        if (swatchColor != null) {
            Box(
                modifier = Modifier
                    .size(12.dp)
                    .clip(CircleShape)
                    .background(swatchColor)
                    .border(0.8.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.7f), CircleShape)
            )
        }
        badges.forEach { spec ->
            val (bg, fg) = spec.tone.colors()
            SpecialTonalBadge(
                text = spec.text,
                containerColor = bg,
                contentColor = fg
            )
        }
    }
}

internal fun buildTemplateParamMetaLine(param: InspectedTemplateParam): String {
    val parts = mutableListOf<String>()
    if (param.label.isNotBlank() && param.label != param.name) {
        parts += param.label
    }
    if (param.description.isNotBlank() && param.description != param.label) {
        parts += param.description
    }
    if (param.aliases.isNotEmpty()) {
        parts += "别名: ${param.aliases.take(3).joinToString("/")}"
    }
    param.primaryTypeHint?.takeIf {
        it != TemplateParamTypeHint.STRING && it != TemplateParamTypeHint.SMW_PROPERTY && it != TemplateParamTypeHint.LIST
    }?.let { parts += "类型: ${it.label}" }
    if (param.isList && !param.listDelimiter.isNullOrBlank()) {
        parts += "分隔: ${param.listDelimiter}"
    }
    if (!param.defaultValue.isNullOrBlank()) {
        parts += "默认: ${param.defaultValue}"
    }
    if (param.enumValues.isNotEmpty()) {
        val preview = param.enumValues.take(6).joinToString(" / ")
        parts += if (param.enumValues.size > 6) "候选: $preview…" else "候选: $preview"
    }
    if (param.smwProperties.isNotEmpty()) {
        parts += "属性: ${param.smwProperties.take(3).joinToString("、")}"
    }
    if (param.relatedVariables.isNotEmpty()) {
        parts += "变量: ${param.relatedVariables.take(3).joinToString("、")}"
    }
    if (param.isDynamicKey && !param.dynamicPattern.isNullOrBlank()) {
        parts += "模式: ${param.dynamicPattern}"
    }
    return parts.joinToString(" · ")
}

@Composable
private fun dependencyKindColors(kind: ParamDependencyKind): Pair<Color, Color> = when (kind) {
    ParamDependencyKind.GUARDS -> MaterialTheme.colorScheme.primaryContainer to MaterialTheme.colorScheme.onPrimaryContainer
    ParamDependencyKind.FALLBACK -> MaterialTheme.colorScheme.secondaryContainer to MaterialTheme.colorScheme.onSecondaryContainer
    ParamDependencyKind.VAR_FLOW -> MaterialTheme.colorScheme.tertiaryContainer to MaterialTheme.colorScheme.onTertiaryContainer
    ParamDependencyKind.DERIVES -> MaterialTheme.colorScheme.surfaceContainerHighest to MaterialTheme.colorScheme.primary
}

@Composable
private fun dependencyLineColor(kind: ParamDependencyKind): Color = when (kind) {
    ParamDependencyKind.GUARDS -> MaterialTheme.colorScheme.primary.copy(alpha = 0.68f)
    ParamDependencyKind.FALLBACK -> MaterialTheme.colorScheme.secondary.copy(alpha = 0.72f)
    ParamDependencyKind.VAR_FLOW -> MaterialTheme.colorScheme.tertiary.copy(alpha = 0.75f)
    ParamDependencyKind.DERIVES -> MaterialTheme.colorScheme.outline.copy(alpha = 0.85f)
}

/**
 * Portrait-first grouped dependency tree card for the 「参数」Tab.
 * Renders the trigger/root parameter (or indexed group) as a parent card, then connects
 * controlled/dependent child parameters below with smooth rounded L-shaped connectors via
 * [Modifier.drawBehind] (zero IntrinsicSize usage, zero overlap, >=48dp touch targets).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ParamDependencyClusterCard(
    cluster: ParamTreeEntry.DependencyCluster,
    onParamClick: (InspectedTemplateParam) -> Unit,
    modifier: Modifier = Modifier
) {
    var rootGroupExpanded by remember(cluster.stableKey) { mutableStateOf(false) }
    val expandedChildGroups = remember(cluster.stableKey) { mutableStateMapOf<String, Boolean>() }

    val (rootAllDeprecated, rootPartialDeprecated) = remember(cluster.rootGroupMembers, cluster.rootParam) {
        if (cluster.rootGroup != null) {
            groupDeprecationState(cluster.rootGroupMembers)
        } else {
            isParamDeprecated(cluster.rootParam) to false
        }
    }

    val trunkColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.82f)

    Column(modifier = modifier.fillMaxWidth()) {
        // Parent trigger/root card
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = if (rootAllDeprecated) {
                MaterialTheme.colorScheme.surfaceContainerLowest
            } else {
                MaterialTheme.colorScheme.surfaceContainerLow
            },
            border = BorderStroke(
                width = 0.8.dp,
                color = MaterialTheme.colorScheme.primary.copy(alpha = 0.24f)
            ),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                val rootClickable = if (cluster.rootGroup != null) {
                    { rootGroupExpanded = !rootGroupExpanded }
                } else {
                    { onParamClick(cluster.rootParam) }
                }
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 52.dp)
                        .clickable(onClick = rootClickable)
                        .padding(horizontal = 15.dp, vertical = 11.dp),
                    verticalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = cluster.rootGroup?.groupKey ?: cluster.rootParam.name,
                            style = MaterialTheme.typography.titleSmall.copy(
                                fontWeight = FontWeight.ExtraBold,
                                fontFamily = ThbCodeFontFamily,
                                textDecoration = if (rootAllDeprecated) TextDecoration.LineThrough else TextDecoration.None
                            ),
                            color = if (rootAllDeprecated) {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            } else {
                                MaterialTheme.colorScheme.onSurface
                            },
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )

                        SpecialTonalBadge(
                            text = "关联 ${cluster.children.size}",
                            containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.85f),
                            contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                        )

                        if (cluster.rootGroup != null) {
                            SpecialTonalBadge(
                                text = "${cluster.rootGroupMembers.size} 项",
                                containerColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.8f),
                                contentColor = MaterialTheme.colorScheme.onSecondaryContainer
                            )
                            if (rootAllDeprecated) {
                                SpecialTonalBadge(
                                    text = "废弃",
                                    containerColor = MaterialTheme.colorScheme.errorContainer,
                                    contentColor = MaterialTheme.colorScheme.onErrorContainer
                                )
                            } else if (rootPartialDeprecated) {
                                SpecialTonalBadge(
                                    text = "含废弃",
                                    containerColor = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.6f),
                                    contentColor = MaterialTheme.colorScheme.onErrorContainer
                                )
                            }
                            Icon(
                                imageVector = if (rootGroupExpanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                                contentDescription = if (rootGroupExpanded) "收起序号组" else "展开序号组",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp)
                            )
                        } else {
                            TemplateParamSemanticBadges(
                                param = cluster.rootParam,
                                isClusterRoot = true
                            )
                        }
                    }

                    val rootMeta = remember(cluster.rootParam) { buildTemplateParamMetaLine(cluster.rootParam) }
                    if (rootMeta.isNotBlank()) {
                        Text(
                            text = rootMeta,
                            style = MaterialTheme.typography.bodySmall.copy(lineHeight = 17.sp),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                if (cluster.rootGroup != null) {
                    AnimatedVisibility(
                        visible = rootGroupExpanded,
                        enter = wikiExpandTransition(),
                        exit = wikiCollapseTransition()
                    ) {
                        IndexedGroupMemberChipList(
                            members = cluster.rootGroupMembers,
                            onParamClick = onParamClick
                        )
                    }
                }
            }
        }

        // Attached dependent children with rounded L-shaped connectors
        cluster.children.forEachIndexed { idx, child ->
            val hasNextDepth1 = cluster.children.drop(idx + 1).any { it.depth == 1 }
            val hasNextSameDepth = run {
                var found = false
                for (j in (idx + 1) until cluster.children.size) {
                    val d = cluster.children[j].depth
                    if (d < child.depth) break
                    if (d == child.depth) {
                        found = true
                        break
                    }
                }
                found
            }
            val nextIsNestedChild = cluster.children.getOrNull(idx + 1)?.depth?.let { it > child.depth } == true
            val lineColor = dependencyLineColor(child.edge.kind)
            val isChildGroupExpanded = child.group != null && expandedChildGroups[child.group.groupKey] == true

            val startIndent = if (child.depth >= 2) 44.dp else 26.dp

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .drawBehind {
                        val strokePx = 1.8.dp.toPx()
                        val cornerR = 9.dp.toPx()
                        val depth1X = 14.dp.toPx()
                        val depth2X = 32.dp.toPx()
                        val branchX = if (child.depth >= 2) depth2X else depth1X
                        val endX = startIndent.toPx() - 2.dp.toPx()
                        val midY = min(size.height * 0.5f, 30.dp.toPx())

                        if (child.depth >= 2 && hasNextDepth1) {
                            drawLine(
                                color = trunkColor,
                                start = Offset(depth1X, 0f),
                                end = Offset(depth1X, size.height),
                                strokeWidth = strokePx,
                                cap = StrokeCap.Round
                            )
                        }

                        val dashEffect = when (child.edge.kind) {
                            ParamDependencyKind.FALLBACK -> PathEffect.dashPathEffect(floatArrayOf(9f, 6f), 0f)
                            ParamDependencyKind.DERIVES -> PathEffect.dashPathEffect(floatArrayOf(10f, 5f, 3f, 5f), 0f)
                            else -> null
                        }
                        val path = Path().apply {
                            moveTo(branchX, 0f)
                            lineTo(branchX, (midY - cornerR).coerceAtLeast(0f))
                            quadraticTo(branchX, midY, (branchX + cornerR).coerceAtMost(endX), midY)
                            lineTo(endX, midY)
                        }
                        drawPath(
                            path = path,
                            color = lineColor,
                            style = Stroke(
                                width = strokePx,
                                cap = StrokeCap.Round,
                                join = StrokeJoin.Round,
                                pathEffect = dashEffect
                            )
                        )

                        drawCircle(
                            color = lineColor,
                            radius = 2.6.dp.toPx(),
                            center = Offset(endX, midY)
                        )

                        if (hasNextSameDepth) {
                            drawLine(
                                color = trunkColor,
                                start = Offset(branchX, (midY - cornerR).coerceAtLeast(0f)),
                                end = Offset(branchX, size.height),
                                strokeWidth = strokePx,
                                cap = StrokeCap.Round
                            )
                        }

                        if (child.depth == 1 && nextIsNestedChild) {
                            drawLine(
                                color = trunkColor,
                                start = Offset(depth2X, size.height - 8.dp.toPx()),
                                end = Offset(depth2X, size.height),
                                strokeWidth = strokePx,
                                cap = StrokeCap.Round
                            )
                        }
                    }
                    .padding(start = startIndent, top = 5.dp)
            ) {
                DependentParamChildRow(
                    child = child,
                    groupExpanded = isChildGroupExpanded,
                    onToggleGroupExpand = {
                        child.group?.let { grp ->
                            expandedChildGroups[grp.groupKey] = !isChildGroupExpanded
                        }
                    },
                    onParamClick = onParamClick
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DependentParamChildRow(
    child: ParamDependencyChildItem,
    groupExpanded: Boolean,
    onToggleGroupExpand: () -> Unit,
    onParamClick: (InspectedTemplateParam) -> Unit
) {
    val (allDeprecated, partialDeprecated) = remember(child.group, child.groupMembers, child.param) {
        if (child.group != null) {
            groupDeprecationState(child.groupMembers)
        } else {
            isParamDeprecated(child.param) to false
        }
    }
    val (edgeBg, edgeFg) = dependencyKindColors(child.edge.kind)
    val metaLine = remember(child.param) { buildTemplateParamMetaLine(child.param) }

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = if (allDeprecated) {
            MaterialTheme.colorScheme.surfaceContainerLowest
        } else {
            MaterialTheme.colorScheme.surfaceContainer
        },
        border = BorderStroke(0.6.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .clickable(
                        onClick = if (child.group != null) onToggleGroupExpand else {
                            { onParamClick(child.param) }
                        }
                    )
                    .padding(horizontal = 12.dp, vertical = 9.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    val edgeChipLabel = remember(child.edge) {
                        when {
                            child.edge.kind == ParamDependencyKind.VAR_FLOW && !child.edge.viaVariable.isNullOrBlank() ->
                                "#var:${child.edge.viaVariable}"
                            child.edge.kind == ParamDependencyKind.GUARDS -> "条件生效"
                            else -> child.edge.kind.shortLabel
                        }
                    }
                    SpecialTonalBadge(
                        text = edgeChipLabel,
                        containerColor = edgeBg,
                        contentColor = edgeFg
                    )
                    if (child.edge.confidence != TemplateInferenceConfidence.CONFIRMED) {
                        SpecialTonalBadge(
                            text = child.edge.confidence.label,
                            containerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                            contentColor = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Text(
                        text = child.group?.groupKey ?: child.param.name,
                        style = MaterialTheme.typography.titleSmall.copy(
                            fontWeight = FontWeight.Bold,
                            fontFamily = ThbCodeFontFamily,
                            textDecoration = if (allDeprecated) TextDecoration.LineThrough else TextDecoration.None
                        ),
                        color = if (allDeprecated) {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        } else {
                            MaterialTheme.colorScheme.onSurface
                        },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    if (child.group != null) {
                        if (allDeprecated) {
                            SpecialTonalBadge(
                                text = "废弃",
                                containerColor = MaterialTheme.colorScheme.errorContainer,
                                contentColor = MaterialTheme.colorScheme.onErrorContainer
                            )
                        } else if (partialDeprecated) {
                            SpecialTonalBadge(
                                text = "含废弃",
                                containerColor = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.6f),
                                contentColor = MaterialTheme.colorScheme.onErrorContainer
                            )
                        }
                        Icon(
                            imageVector = if (groupExpanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                            contentDescription = if (groupExpanded) "收起序号组" else "展开序号组",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }

                if (child.group == null) {
                    TemplateParamSemanticBadges(
                        param = child.param,
                        suppressConditionalBadge = (child.edge.kind == ParamDependencyKind.GUARDS)
                    )
                }

                if (metaLine.isNotBlank()) {
                    Text(
                        text = metaLine,
                        style = MaterialTheme.typography.bodySmall.copy(lineHeight = 16.sp),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            if (child.group != null) {
                AnimatedVisibility(
                    visible = groupExpanded,
                    enter = wikiExpandTransition(),
                    exit = wikiCollapseTransition()
                ) {
                    IndexedGroupMemberChipList(
                        members = child.groupMembers,
                        onParamClick = onParamClick
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun IndexedGroupMemberChipList(
    members: List<InspectedTemplateParam>,
    onParamClick: (InspectedTemplateParam) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 12.dp, end = 12.dp, bottom = 10.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        HorizontalDivider(
            thickness = 0.5.dp,
            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
        )
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.padding(top = 4.dp)
        ) {
            members.forEach { member ->
                val deprecated = isParamDeprecated(member)
                Surface(
                    onClick = { onParamClick(member) },
                    shape = CircleShape,
                    color = if (deprecated) {
                        MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.35f)
                    } else {
                        MaterialTheme.colorScheme.surfaceContainerHigh
                    },
                    border = BorderStroke(
                        width = 0.5.dp,
                        color = if (deprecated) {
                            MaterialTheme.colorScheme.error.copy(alpha = 0.45f)
                        } else {
                            MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)
                        }
                    )
                ) {
                    Text(
                        text = member.name,
                        style = MaterialTheme.typography.labelMedium.copy(
                            fontFamily = ThbCodeFontFamily,
                            fontWeight = FontWeight.SemiBold,
                            textDecoration = if (deprecated) TextDecoration.LineThrough else TextDecoration.None
                        ),
                        color = if (deprecated) {
                            MaterialTheme.colorScheme.onErrorContainer
                        } else {
                            MaterialTheme.colorScheme.onSurface
                        },
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                    )
                }
            }
        }
    }
}
