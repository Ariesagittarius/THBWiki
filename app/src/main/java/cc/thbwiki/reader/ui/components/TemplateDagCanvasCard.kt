package cc.thbwiki.reader.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccountTree
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CenterFocusStrong
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CloseFullscreen
import androidx.compose.material.icons.rounded.OpenInFull
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cc.thbwiki.reader.data.template.ParamDependencyKind
import cc.thbwiki.reader.data.template.TemplateDagEdge
import cc.thbwiki.reader.data.template.TemplateDagFocusSet
import cc.thbwiki.reader.data.template.TemplateDagLayer
import cc.thbwiki.reader.data.template.TemplateDagLayoutEngine
import cc.thbwiki.reader.data.template.TemplateDagNode
import cc.thbwiki.reader.data.template.TemplateDependencyGraphBuilder
import cc.thbwiki.reader.data.template.TemplateInspectionReport
import cc.thbwiki.reader.ui.screens.special.SpecialTonalBadge
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import cc.thbwiki.reader.ui.theme.ThbCodeFontFamily

/**
 * Interactive Sugiyama-layered DAG topology card for the 「结构」Tab.
 * Powered by the pure-Kotlin [TemplateDagLayoutEngine] with semantic-priority cycle breaking,
 * dummy-node crossing avoidance, dedicated back-edge outer channel, pinch-to-zoom, pan,
 * and tap-to-focus upstream/downstream highlighting.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TemplateLayeredDagCard(
    report: TemplateInspectionReport,
    onOpenTemplateInspector: (String) -> Unit,
    onInspectLuaModule: ((moduleName: String, functionName: String?) -> Unit)? = null,
    onOpenArticle: ((String) -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val dag = remember(report.fullTitle, report.dependencies, report.dataFlowLinks, report.smwProperties) {
        TemplateDependencyGraphBuilder.buildLayeredDag(report)
    }
    if (dag.isEmpty) return

    val density = LocalDensity.current
    val textMeasurer = rememberTextMeasurer()

    var expandedHeight by remember(report.fullTitle) { mutableStateOf(false) }
    val animatedCanvasHeight by animateDpAsState(
        targetValue = if (expandedHeight) 460.dp else 320.dp,
        animationSpec = MaterialTheme.motionScheme.defaultSpatialSpec(),
        label = "dagCanvasHeight"
    )
    val safeCanvasHeight = safeNonNegativeDp(animatedCanvasHeight, min = 240.dp)

    var viewportSize by remember { mutableStateOf(IntSize.Zero) }
    var scale by remember(report.fullTitle) { mutableFloatStateOf(1f) }
    var offset by remember(report.fullTitle) { mutableStateOf(Offset.Zero) }
    var hasAutoFitted by remember(report.fullTitle) { mutableStateOf(false) }
    var focusedNodeId by remember(report.fullTitle) { mutableStateOf<String?>(null) }

    val focusSet: TemplateDagFocusSet? = remember(dag, focusedNodeId) {
        focusedNodeId?.let { TemplateDependencyGraphBuilder.computeFocusHighlight(dag, it) }
    }

    val layoutResult = remember(dag, density) {
        with(density) {
            TemplateDagLayoutEngine.layout(
                dag = dag,
                config = TemplateDagLayoutEngine.DagLayoutConfig(
                    nodeWidth = 136.dp.toPx(),
                    nodeHeight = 38.dp.toPx(),
                    dummyHeight = 16.dp.toPx(),
                    colGap = 62.dp.toPx(),
                    rowGap = 14.dp.toPx(),
                    padX = 24.dp.toPx(),
                    padTop = 54.dp.toPx(),
                    padBottom = 24.dp.toPx(),
                    headerY = 16.dp.toPx(),
                    backEdgeChannelGap = 24.dp.toPx(),
                    backEdgeLaneSpacing = 20.dp.toPx()
                )
            )
        }
    }

    fun fitToViewport() {
        if (viewportSize.width <= 0 || viewportSize.height <= 0) return
        val sx = (viewportSize.width * 0.94f) / layoutResult.contentWidth.coerceAtLeast(1f)
        val sy = (viewportSize.height * 0.90f) / layoutResult.contentHeight.coerceAtLeast(1f)
        val fitted = safeNormalizedFraction(min(sx, sy), min = 0.30f, max = 1.20f)
        scale = fitted
        val tx = (viewportSize.width - layoutResult.contentWidth * fitted) * 0.5f
        val ty = ((viewportSize.height - layoutResult.contentHeight * fitted) * 0.5f).coerceAtLeast(4f)
        offset = Offset(
            x = if (tx.isFinite()) tx else 0f,
            y = if (ty.isFinite()) ty else 4f
        )
    }

    LaunchedEffect(viewportSize, layoutResult) {
        if (!hasAutoFitted && viewportSize.width > 0 && viewportSize.height > 0) {
            fitToViewport()
            hasAutoFitted = true
        }
    }

    val colorScheme = MaterialTheme.colorScheme
    val nodeLabelStyle = MaterialTheme.typography.labelMedium.copy(
        fontFamily = ThbCodeFontFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 11.5.sp
    )
    val layerHeaderStyle = MaterialTheme.typography.labelSmall.copy(
        fontWeight = FontWeight.Bold,
        fontSize = 10.5.sp
    )
    val edgePillStyle = MaterialTheme.typography.labelSmall.copy(
        fontFamily = ThbCodeFontFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 9.5.sp
    )

    val nodeById = remember(dag) { dag.nodes.associateBy { it.id } }

    Surface(
        shape = RoundedCornerShape(22.dp),
        color = colorScheme.surfaceContainerLow,
        border = BorderStroke(0.6.dp, colorScheme.outlineVariant.copy(alpha = 0.55f)),
        modifier = modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Card title & controls
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.AccountTree,
                    contentDescription = null,
                    tint = colorScheme.primary,
                    modifier = Modifier.size(18.dp)
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "参数依赖拓扑",
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.ExtraBold),
                        color = colorScheme.onSurface
                    )
                    Text(
                        text = "${dag.nodes.size} 节点 · ${dag.edges.size} 边 · ${layoutResult.columns.size} 层",
                        style = MaterialTheme.typography.labelSmall,
                        color = colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                IconButton(
                    onClick = { scale = safeNormalizedFraction(scale * 0.84f, min = 0.30f, max = 2.4f) },
                    modifier = Modifier.size(32.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Remove,
                        contentDescription = "缩小",
                        tint = colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(17.dp)
                    )
                }
                IconButton(
                    onClick = { fitToViewport() },
                    modifier = Modifier.size(32.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.CenterFocusStrong,
                        contentDescription = "适配视图",
                        tint = colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(17.dp)
                    )
                }
                IconButton(
                    onClick = { scale = safeNormalizedFraction(scale * 1.18f, min = 0.30f, max = 2.4f) },
                    modifier = Modifier.size(32.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Add,
                        contentDescription = "放大",
                        tint = colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(17.dp)
                    )
                }
                IconButton(
                    onClick = { expandedHeight = !expandedHeight },
                    modifier = Modifier.size(32.dp)
                ) {
                    Icon(
                        imageVector = if (expandedHeight) Icons.Rounded.CloseFullscreen else Icons.Rounded.OpenInFull,
                        contentDescription = if (expandedHeight) "缩小画布" else "展开画布",
                        tint = colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }

            // Legend row
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                DagEdgeLegendItem(
                    label = "条件",
                    color = colorScheme.primary,
                    dashed = false,
                    dashDot = false,
                    pill = false
                )
                DagEdgeLegendItem(
                    label = "回退",
                    color = colorScheme.secondary,
                    dashed = true,
                    dashDot = false,
                    pill = false
                )
                DagEdgeLegendItem(
                    label = "#var 变量",
                    color = colorScheme.tertiary,
                    dashed = false,
                    dashDot = false,
                    pill = true
                )
                DagEdgeLegendItem(
                    label = "派生",
                    color = colorScheme.outline,
                    dashed = false,
                    dashDot = true,
                    pill = false
                )
                if (dag.nodes.any { it.id.startsWith("lua:") }) {
                    DagEdgeLegendItem(
                        label = "Lua 模块",
                        color = lerp(colorScheme.primary, colorScheme.tertiary, 0.55f),
                        dashed = false,
                        dashDot = false,
                        pill = true
                    )
                }
            }

            // Interactive Canvas viewport
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = colorScheme.surfaceContainerLowest,
                border = BorderStroke(0.6.dp, colorScheme.outlineVariant.copy(alpha = 0.5f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(safeCanvasHeight)
                    .clip(RoundedCornerShape(16.dp))
            ) {
                val safeScale = safeNormalizedFraction(scale, min = 0.30f, max = 2.4f)
                val hitSlopPx = with(density) { 6.dp.toPx() }

                Canvas(
                    modifier = Modifier
                        .fillMaxSize()
                        .clipToBounds()
                        .onSizeChanged { viewportSize = it }
                        .pointerInput(dag, layoutResult) {
                            detectTransformGestures { centroid, pan, zoom, _ ->
                                val oldScale = safeNormalizedFraction(scale, min = 0.30f, max = 2.4f)
                                val newScale = safeNormalizedFraction(oldScale * zoom, min = 0.30f, max = 2.4f)
                                val scaleRatio = newScale / oldScale
                                val rawX = (offset.x - centroid.x) * scaleRatio + centroid.x + pan.x
                                val rawY = (offset.y - centroid.y) * scaleRatio + centroid.y + pan.y
                                val margin = 120f
                                val minX = -(layoutResult.contentWidth * newScale) + margin
                                val maxX = viewportSize.width.toFloat() - margin
                                val minY = -(layoutResult.contentHeight * newScale) + margin
                                val maxY = viewportSize.height.toFloat() - margin
                                scale = newScale
                                offset = Offset(
                                    x = if (rawX.isFinite()) rawX.coerceIn(min(minX, maxX), max(minX, maxX)) else 0f,
                                    y = if (rawY.isFinite()) rawY.coerceIn(min(minY, maxY), max(minY, maxY)) else 0f
                                )
                            }
                        }
                        .pointerInput(dag, layoutResult) {
                            detectTapGestures { tap ->
                                val curScale = safeNormalizedFraction(scale, min = 0.30f, max = 2.4f)
                                val gx = (tap.x - offset.x) / curScale
                                val gy = (tap.y - offset.y) / curScale
                                val hit = layoutResult.nodeBoxes.entries.firstOrNull { (_, r) ->
                                    gx >= r.left - hitSlopPx &&
                                        gx <= r.right + hitSlopPx &&
                                        gy >= r.top - hitSlopPx &&
                                        gy <= r.bottom + hitSlopPx
                                }?.key
                                focusedNodeId = when {
                                    hit == null -> null
                                    hit == focusedNodeId -> null
                                    else -> hit
                                }
                            }
                        }
                ) {
                    withTransform({
                        translate(left = offset.x, top = offset.y)
                        scale(scaleX = safeScale, scaleY = safeScale, pivot = Offset.Zero)
                    }) {
                        // 1. Dynamic column headers (with guaranteed top margin)
                        for (col in layoutResult.columns) {
                            val headerLayout = textMeasurer.measure(
                                text = col.label,
                                style = layerHeaderStyle.copy(color = colorScheme.onSurfaceVariant),
                                maxLines = 1
                            )
                            drawText(
                                textLayoutResult = headerLayout,
                                topLeft = Offset(
                                    x = col.centerX - headerLayout.size.width * 0.5f,
                                    y = layoutResult.headerY
                                )
                            )
                        }

                        // 2. Routed edges (forward dummy-guided splines + outer-channel back-edges)
                        val highlightedEdges = focusSet?.highlightedEdgeIds
                        for (routed in layoutResult.routedEdges) {
                            val edge = routed.edge
                            val isHighlighted = highlightedEdges == null || edge.id in highlightedEdges
                            val alpha = if (isHighlighted) 0.92f else 0.16f
                            val strokeW = (if (highlightedEdges != null && isHighlighted) 2.4.dp else 1.7.dp).toPx()

                            val baseColor = when (edge.kind) {
                                ParamDependencyKind.GUARDS -> colorScheme.primary
                                ParamDependencyKind.FALLBACK -> colorScheme.secondary
                                ParamDependencyKind.VAR_FLOW -> colorScheme.tertiary
                                ParamDependencyKind.DERIVES -> colorScheme.outline
                                null -> colorScheme.onSurfaceVariant.copy(alpha = 0.7f)
                            }.copy(alpha = alpha)

                            val pathEffect = when (edge.kind) {
                                ParamDependencyKind.FALLBACK -> PathEffect.dashPathEffect(floatArrayOf(11f, 7f), 0f)
                                ParamDependencyKind.DERIVES -> PathEffect.dashPathEffect(floatArrayOf(12f, 5f, 3f, 5f), 0f)
                                else -> null
                            }

                            drawSugiyamaRoutedEdge(
                                routed = routed,
                                color = baseColor,
                                strokeWidth = strokeW,
                                pathEffect = pathEffect,
                                pillLabel = resolveDagEdgePillLabel(edge, nodeById),
                                pillBg = when (edge.kind) {
                                    ParamDependencyKind.VAR_FLOW -> colorScheme.tertiaryContainer.copy(alpha = if (isHighlighted) 0.96f else 0.2f)
                                    else -> colorScheme.surfaceContainerHighest.copy(alpha = if (isHighlighted) 0.92f else 0.2f)
                                },
                                pillFg = when (edge.kind) {
                                    ParamDependencyKind.VAR_FLOW -> colorScheme.onTertiaryContainer.copy(alpha = alpha)
                                    else -> colorScheme.onSurfaceVariant.copy(alpha = alpha)
                                },
                                textMeasurer = textMeasurer,
                                edgePillStyle = edgePillStyle
                            )
                        }

                        // 3. Nodes (layered rounded pills)
                        val highlightedNodes = focusSet?.allHighlightedNodeIds
                        for (node in dag.nodes) {
                            val box = layoutResult.nodeBoxes[node.id] ?: continue
                            val rect = Rect(box.left, box.top, box.right, box.bottom)
                            val isFocused = focusedNodeId == node.id
                            val isHighlighted = highlightedNodes == null || node.id in highlightedNodes
                            val alpha = if (isHighlighted) 1f else 0.22f

                            val (fillBase, textBase, strokeBase) = when (node.layer) {
                                TemplateDagLayer.TRIGGER_PARAM -> Triple(
                                    colorScheme.primaryContainer,
                                    colorScheme.onPrimaryContainer,
                                    colorScheme.primary
                                )
                                TemplateDagLayer.PAGE_VARIABLE -> Triple(
                                    colorScheme.tertiaryContainer,
                                    colorScheme.onTertiaryContainer,
                                    colorScheme.tertiary
                                )
                                TemplateDagLayer.DEPENDENT_PARAM -> Triple(
                                    colorScheme.secondaryContainer,
                                    colorScheme.onSecondaryContainer,
                                    colorScheme.secondary
                                )
                                TemplateDagLayer.OUTPUT_TARGET -> if (node.id.startsWith("lua:")) {
                                    Triple(
                                        lerp(colorScheme.primaryContainer, colorScheme.tertiaryContainer, 0.55f),
                                        colorScheme.onTertiaryContainer,
                                        lerp(colorScheme.primary, colorScheme.tertiary, 0.55f)
                                    )
                                } else {
                                    Triple(
                                        colorScheme.surfaceContainerHigh,
                                        colorScheme.onSurface,
                                        colorScheme.outline
                                    )
                                }
                            }

                            val corner = CornerRadius(12.dp.toPx(), 12.dp.toPx())
                            drawRoundRect(
                                color = fillBase.copy(alpha = alpha),
                                topLeft = rect.topLeft,
                                size = rect.size,
                                cornerRadius = corner
                            )
                            drawRoundRect(
                                color = if (isFocused) colorScheme.primary else strokeBase.copy(alpha = alpha * 0.55f),
                                topLeft = rect.topLeft,
                                size = rect.size,
                                cornerRadius = corner,
                                style = Stroke(width = if (isFocused) 2.4.dp.toPx() else 1.dp.toPx())
                            )

                            val maxTextWidth = (rect.width - 14.dp.toPx()).toInt().coerceAtLeast(24)
                            val labelLayout = textMeasurer.measure(
                                text = node.label,
                                style = nodeLabelStyle.copy(
                                    color = textBase.copy(alpha = alpha),
                                    textDecoration = if (node.isDeprecated) TextDecoration.LineThrough else TextDecoration.None
                                ),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                constraints = Constraints(maxWidth = maxTextWidth)
                            )
                            drawText(
                                textLayoutResult = labelLayout,
                                topLeft = Offset(
                                    x = rect.center.x - labelLayout.size.width * 0.5f,
                                    y = rect.center.y - labelLayout.size.height * 0.5f
                                )
                            )
                        }
                    }
                }
            }

            // Focus inspector panel when a node is selected
            AnimatedVisibility(
                visible = focusSet != null,
                enter = wikiExpandTransition(),
                exit = wikiCollapseTransition()
            ) {
                focusSet?.let { activeFocus ->
                    val focusedNode = nodeById[activeFocus.focusedNodeId]
                    if (focusedNode != null) {
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = colorScheme.surfaceContainer,
                            border = BorderStroke(0.6.dp, colorScheme.primary.copy(alpha = 0.3f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Text(
                                        text = "聚焦: ${focusedNode.label}",
                                        style = MaterialTheme.typography.labelLarge.copy(
                                            fontWeight = FontWeight.Bold,
                                            fontFamily = ThbCodeFontFamily
                                        ),
                                        color = colorScheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f)
                                    )
                                    SpecialTonalBadge(
                                        text = "上游 ${activeFocus.upstreamNodeIds.size} · 下游 ${activeFocus.downstreamNodeIds.size}",
                                        containerColor = colorScheme.primaryContainer.copy(alpha = 0.85f),
                                        contentColor = colorScheme.onPrimaryContainer
                                    )
                                    IconButton(
                                        onClick = { focusedNodeId = null },
                                        modifier = Modifier.size(26.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Close,
                                            contentDescription = "取消聚焦",
                                            tint = colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                }

                                if (focusedNode.id.startsWith("tpl:")) {
                                    val subTplName = focusedNode.id.removePrefix("tpl:")
                                    Surface(
                                        onClick = { onOpenTemplateInspector(subTplName) },
                                        shape = CircleShape,
                                        color = colorScheme.primaryContainer
                                    ) {
                                        Text(
                                            text = "查看子模板 $subTplName",
                                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                            color = colorScheme.onPrimaryContainer,
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                                        )
                                    }
                                } else if (focusedNode.id.startsWith("lua:")) {
                                    val rawLua = focusedNode.id.removePrefix("lua:")
                                    val modName = rawLua.substringBefore('#')
                                    val fnName = rawLua.substringAfter('#', "").ifBlank { null }
                                    FlowRow(
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        if (onInspectLuaModule != null) {
                                            Surface(
                                                onClick = { onInspectLuaModule(modName, fnName) },
                                                shape = CircleShape,
                                                color = lerp(colorScheme.primaryContainer, colorScheme.tertiaryContainer, 0.55f)
                                            ) {
                                                Text(
                                                    text = "分析与调试",
                                                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                                    color = colorScheme.onTertiaryContainer,
                                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp)
                                                )
                                            }
                                        }
                                        if (onOpenArticle != null) {
                                            Surface(
                                                onClick = { onOpenArticle("模块:$modName") },
                                                shape = CircleShape,
                                                color = colorScheme.surfaceContainerHigh
                                            ) {
                                                Text(
                                                    text = "查看源码",
                                                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                                    color = colorScheme.onSurfaceVariant,
                                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp)
                                                )
                                            }
                                        }
                                    }
                                }

                                if (activeFocus.upstreamNodeIds.isNotEmpty()) {
                                    DagFocusNeighborRow(
                                        title = "上游触发",
                                        nodeIds = activeFocus.upstreamNodeIds,
                                        nodeById = nodeById,
                                        onSelectNode = { focusedNodeId = it }
                                    )
                                }
                                if (activeFocus.downstreamNodeIds.isNotEmpty()) {
                                    DagFocusNeighborRow(
                                        title = "下游影响",
                                        nodeIds = activeFocus.downstreamNodeIds,
                                        nodeById = nodeById,
                                        onSelectNode = { focusedNodeId = it }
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
private fun DagFocusNeighborRow(
    title: String,
    nodeIds: Set<String>,
    nodeById: Map<String, TemplateDagNode>,
    onSelectNode: (String) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            text = title,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            nodeIds.take(10).forEach { id ->
                val node = nodeById[id] ?: return@forEach
                Surface(
                    onClick = { onSelectNode(id) },
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                ) {
                    Text(
                        text = node.label,
                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = ThbCodeFontFamily),
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun DagEdgeLegendItem(
    label: String,
    color: Color,
    dashed: Boolean,
    dashDot: Boolean,
    pill: Boolean
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        if (pill) {
            Box(
                modifier = Modifier
                    .size(width = 16.dp, height = 9.dp)
                    .clip(CircleShape)
                    .background(color.copy(alpha = 0.85f))
            )
        } else {
            Canvas(modifier = Modifier.size(width = 18.dp, height = 8.dp)) {
                val y = size.height * 0.5f
                val effect = when {
                    dashed -> PathEffect.dashPathEffect(floatArrayOf(6f, 4f), 0f)
                    dashDot -> PathEffect.dashPathEffect(floatArrayOf(7f, 3f, 2f, 3f), 0f)
                    else -> null
                }
                drawLine(
                    color = color,
                    start = Offset(0f, y),
                    end = Offset(size.width, y),
                    strokeWidth = 2.dp.toPx(),
                    cap = StrokeCap.Round,
                    pathEffect = effect
                )
            }
        }
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

private fun DrawScope.drawSugiyamaRoutedEdge(
    routed: TemplateDagLayoutEngine.DagRoutedEdge,
    color: Color,
    strokeWidth: Float,
    pathEffect: PathEffect?,
    pillLabel: String?,
    pillBg: Color,
    pillFg: Color,
    textMeasurer: TextMeasurer,
    edgePillStyle: TextStyle
) {
    val pts = routed.waypoints
    if (pts.size < 2) return

    val path = Path()
    val endPt: Offset
    val tangentFrom: Offset

    if (routed.isBackEdge && pts.size >= 4) {
        // Outer bottom channel U-route with smooth rounded corners
        val p0 = Offset(pts[0].x, pts[0].y)
        val p1 = Offset(pts[1].x, pts[1].y)
        val p2 = Offset(pts[2].x, pts[2].y)
        val p3 = Offset(pts[3].x, pts[3].y)
        val rMax = min(14.dp.toPx(), abs(p1.x - p2.x) * 0.35f)
        val dirX = if (p2.x >= p1.x) 1f else -1f
        val dy1 = (p1.y - p0.y).coerceAtLeast(1f)
        val dy2 = (p2.y - p3.y).coerceAtLeast(1f)
        val r1 = min(rMax, dy1 * 0.45f)
        val r2 = min(rMax, dy2 * 0.45f)

        path.moveTo(p0.x, p0.y)
        path.lineTo(p1.x, p1.y - r1)
        path.quadraticTo(p1.x, p1.y, p1.x + dirX * r1, p1.y)
        path.lineTo(p2.x - dirX * r2, p2.y)
        path.quadraticTo(p2.x, p2.y, p2.x, p2.y - r2)
        path.lineTo(p3.x, p3.y)

        endPt = p3
        tangentFrom = Offset(p2.x, p2.y - r2)
    } else {
        // Forward path: cubic S-curves across inter-column gaps, horizontal pass-through inside dummy lanes
        val first = Offset(pts[0].x, pts[0].y)
        path.moveTo(first.x, first.y)
        var lastCtrl = first
        for (i in 0 until pts.lastIndex) {
            val a = Offset(pts[i].x, pts[i].y)
            val b = Offset(pts[i + 1].x, pts[i + 1].y)
            if (abs(a.y - b.y) < 0.01f) {
                path.lineTo(b.x, b.y)
                lastCtrl = a
            } else {
                val dx = (b.x - a.x) * 0.48f
                val c1 = Offset(a.x + dx, a.y)
                val c2 = Offset(b.x - dx, b.y)
                path.cubicTo(c1.x, c1.y, c2.x, c2.y, b.x, b.y)
                lastCtrl = c2
            }
        }
        endPt = Offset(pts.last().x, pts.last().y)
        tangentFrom = lastCtrl
    }

    drawPath(
        path = path,
        color = color,
        style = Stroke(
            width = strokeWidth,
            cap = StrokeCap.Round,
            join = StrokeJoin.Round,
            pathEffect = pathEffect
        )
    )

    // Arrowhead oriented along end tangent
    val angle = atan2((endPt.y - tangentFrom.y).toDouble(), (endPt.x - tangentFrom.x).toDouble())
    val arrowLen = 7.dp.toPx()
    val spread = 0.48
    val a1 = Offset(
        x = (endPt.x - arrowLen * cos(angle - spread)).toFloat(),
        y = (endPt.y - arrowLen * sin(angle - spread)).toFloat()
    )
    val a2 = Offset(
        x = (endPt.x - arrowLen * cos(angle + spread)).toFloat(),
        y = (endPt.y - arrowLen * sin(angle + spread)).toFloat()
    )
    val arrowPath = Path().apply {
        moveTo(endPt.x, endPt.y)
        lineTo(a1.x, a1.y)
        lineTo(a2.x, a2.y)
        close()
    }
    drawPath(path = arrowPath, color = color)

    // Optional pill label positioned cleanly at layout-provided anchor
    if (!pillLabel.isNullOrBlank()) {
        val mid = Offset(routed.pillAnchor.x, routed.pillAnchor.y)
        val measured = textMeasurer.measure(
            text = pillLabel.take(14),
            style = edgePillStyle.copy(color = pillFg),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        val padH = 5.dp.toPx()
        val padV = 2.dp.toPx()
        val pillW = measured.size.width + padH * 2f
        val pillH = measured.size.height + padV * 2f
        drawRoundRect(
            color = pillBg,
            topLeft = Offset(mid.x - pillW * 0.5f, mid.y - pillH * 0.5f),
            size = Size(pillW, pillH),
            cornerRadius = CornerRadius(pillH * 0.5f, pillH * 0.5f)
        )
        drawText(
            textLayoutResult = measured,
            topLeft = Offset(
                x = mid.x - measured.size.width * 0.5f,
                y = mid.y - measured.size.height * 0.5f
            )
        )
    }
}

internal fun resolveDagEdgePillLabel(
    edge: TemplateDagEdge,
    nodeById: Map<String, TemplateDagNode>
): String? {
    if (edge.kind == ParamDependencyKind.VAR_FLOW) {
        val fromIsVarNode = edge.fromId.startsWith("var:") ||
            nodeById[edge.fromId]?.layer == TemplateDagLayer.PAGE_VARIABLE
        val toIsVarNode = edge.toId.startsWith("var:") ||
            nodeById[edge.toId]?.layer == TemplateDagLayer.PAGE_VARIABLE
        if (fromIsVarNode || toIsVarNode) {
            return null
        }
        return edge.label
    }
    return if (edge.kind == ParamDependencyKind.DERIVES) edge.label else null
}
