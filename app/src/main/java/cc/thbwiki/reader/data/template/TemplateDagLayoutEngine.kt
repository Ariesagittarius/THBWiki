package cc.thbwiki.reader.data.template

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * Pure Kotlin, Compose-free Sugiyama-style layered DAG layout engine for [TemplateDagGraph].
 *
 * Pipeline:
 * 1. **Semantic-priority cycle breaking**: `GUARDS` / `VAR_FLOW` / output edges form the core
 *    backbone (breaking cycles via 3-color DFS only when core edges themselves cycle); `DERIVES`
 *    and finally `FALLBACK` edges are added forward only if they do not close a cycle, otherwise
 *    marked `isBackEdge = true`.
 * 2. **Kahn topological sort + longest-path layering**: assigns dynamic column indices (`0..maxCol`)
 *    with all `OUTPUT_TARGET` nodes pinned to the rightmost column, eliminating same-column arc pileups.
 * 3. **Virtual dummy nodes + multi-sweep Barycenter ordering**: splits multi-layer forward edges
 *    into strictly 1-layer hops via dummy waypoints participating in layer ordering, geometrically
 *    preventing forward curves from crossing intermediate cards.
 * 4. **Dedicated outer back-edge channel**: routes `isBackEdge` arcs along staggered lanes below
 *    the main graph canvas.
 */
object TemplateDagLayoutEngine {

    data class DagLayoutConfig(
        val nodeWidth: Float = 136f,
        val nodeHeight: Float = 38f,
        val dummyHeight: Float = 16f,
        val colGap: Float = 62f,
        val rowGap: Float = 14f,
        val padX: Float = 22f,
        val padTop: Float = 52f,
        val padBottom: Float = 24f,
        val headerY: Float = 14f,
        val backEdgeChannelGap: Float = 24f,
        val backEdgeLaneSpacing: Float = 20f
    )

    data class DagPoint(val x: Float, val y: Float)

    data class DagRect(
        val left: Float,
        val top: Float,
        val right: Float,
        val bottom: Float
    ) {
        val width: Float get() = right - left
        val height: Float get() = bottom - top
        val centerX: Float get() = (left + right) * 0.5f
        val centerY: Float get() = (top + bottom) * 0.5f
    }

    data class DagLayoutColumn(
        val columnIndex: Int,
        val label: String,
        val centerX: Float,
        val left: Float,
        val right: Float,
        val nodeIds: List<String>
    )

    data class DagRoutedEdge(
        val edge: TemplateDagEdge,
        val isBackEdge: Boolean,
        val fromColumn: Int,
        val toColumn: Int,
        val waypoints: List<DagPoint>,
        val pillAnchor: DagPoint,
        val backEdgeLaneIndex: Int = -1
    )

    data class DagLayoutResult(
        val columns: List<DagLayoutColumn>,
        val nodeBoxes: Map<String, DagRect>,
        val nodeColumns: Map<String, Int>,
        val routedEdges: List<DagRoutedEdge>,
        val backEdgeIds: Set<String>,
        val dummyCount: Int,
        val contentWidth: Float,
        val contentHeight: Float,
        val headerY: Float
    ) {
        val isEmpty: Boolean get() = nodeBoxes.isEmpty()
    }

    private sealed interface LayerItem {
        val id: String
        val column: Int

        data class RealNode(
            val node: TemplateDagNode,
            override val column: Int
        ) : LayerItem {
            override val id: String get() = node.id
        }

        data class DummyNode(
            override val id: String,
            val edgeId: String,
            override val column: Int
        ) : LayerItem
    }

    fun layout(
        dag: TemplateDagGraph,
        config: DagLayoutConfig = DagLayoutConfig()
    ): DagLayoutResult {
        if (dag.nodes.isEmpty()) {
            return DagLayoutResult(
                columns = emptyList(),
                nodeBoxes = emptyMap(),
                nodeColumns = emptyMap(),
                routedEdges = emptyList(),
                backEdgeIds = emptySet(),
                dummyCount = 0,
                contentWidth = 200f,
                contentHeight = 160f,
                headerY = config.headerY
            )
        }

        val nodeById = dag.nodes.associateBy { it.id }
        val validEdges = dag.edges.filter {
            it.fromId in nodeById && it.toId in nodeById && it.fromId != it.toId
        }

        // 1. Semantic-priority cycle breaking
        val (forwardEdges, backEdgeIds) = breakCyclesSemantically(dag.nodes, validEdges)

        // 2. Kahn topological sort + longest-path column assignment
        val nodeColumns = assignTopologicalColumns(dag.nodes, forwardEdges)
        val maxCol = (nodeColumns.values.maxOrNull() ?: 0).coerceAtLeast(0)
        val colCount = maxCol + 1

        // 3. Insert virtual dummy nodes for multi-layer forward edges
        val layerItems = Array(colCount) { mutableListOf<LayerItem>() }
        for (node in dag.nodes) {
            val c = nodeColumns[node.id] ?: 0
            layerItems[c].add(LayerItem.RealNode(node, c))
        }

        val preds = HashMap<String, MutableList<String>>()
        val succs = HashMap<String, MutableList<String>>()
        val edgeDummyChain = HashMap<String, List<String>>()
        var dummyCounter = 0

        for (edge in forwardEdges) {
            val cFrom = nodeColumns[edge.fromId] ?: 0
            val cTo = nodeColumns[edge.toId] ?: 0
            if (cTo <= cFrom + 1) {
                succs.getOrPut(edge.fromId) { mutableListOf() }.add(edge.toId)
                preds.getOrPut(edge.toId) { mutableListOf() }.add(edge.fromId)
                edgeDummyChain[edge.id] = emptyList()
            } else {
                val chain = ArrayList<String>(cTo - cFrom - 1)
                var prevId = edge.fromId
                for (k in (cFrom + 1) until cTo) {
                    val dummyId = "__dummy_${dummyCounter++}"
                    layerItems[k].add(LayerItem.DummyNode(dummyId, edge.id, k))
                    succs.getOrPut(prevId) { mutableListOf() }.add(dummyId)
                    preds.getOrPut(dummyId) { mutableListOf() }.add(prevId)
                    chain += dummyId
                    prevId = dummyId
                }
                succs.getOrPut(prevId) { mutableListOf() }.add(edge.toId)
                preds.getOrPut(edge.toId) { mutableListOf() }.add(prevId)
                edgeDummyChain[edge.id] = chain
            }
        }

        // 4. Multi-sweep Barycenter ordering to minimize crossings
        runBarycenterOrdering(layerItems, preds, succs, sweeps = 4)

        // 5. Geometric coordinate assignment
        val colHeights = FloatArray(colCount) { c ->
            val items = layerItems[c]
            if (items.isEmpty()) {
                config.nodeHeight
            } else {
                var sum = 0f
                for (item in items) {
                    sum += when (item) {
                        is LayerItem.RealNode -> config.nodeHeight
                        is LayerItem.DummyNode -> config.dummyHeight
                    }
                }
                sum + (items.size - 1).coerceAtLeast(0) * config.rowGap
            }
        }
        val maxColHeight = colHeights.maxOrNull()?.coerceAtLeast(config.nodeHeight) ?: config.nodeHeight

        val nodeBoxes = linkedMapOf<String, DagRect>()
        val dummyMidY = HashMap<String, Float>()
        val layoutColumns = ArrayList<DagLayoutColumn>(colCount)

        for (c in 0 until colCount) {
            val colLeft = config.padX + c * (config.nodeWidth + config.colGap)
            val colRight = colLeft + config.nodeWidth
            val colCenterX = colLeft + config.nodeWidth * 0.5f
            val items = layerItems[c]
            val colRealNodes = mutableListOf<TemplateDagNode>()

            var yCursor = config.padTop + (maxColHeight - colHeights[c]) * 0.5f
            for (item in items) {
                when (item) {
                    is LayerItem.RealNode -> {
                        nodeBoxes[item.node.id] = DagRect(
                            left = colLeft,
                            top = yCursor,
                            right = colRight,
                            bottom = yCursor + config.nodeHeight
                        )
                        colRealNodes += item.node
                        yCursor += config.nodeHeight + config.rowGap
                    }
                    is LayerItem.DummyNode -> {
                        dummyMidY[item.id] = yCursor + config.dummyHeight * 0.5f
                        yCursor += config.dummyHeight + config.rowGap
                    }
                }
            }

            layoutColumns += DagLayoutColumn(
                columnIndex = c,
                label = resolveColumnLabel(c, maxCol, colRealNodes),
                centerX = colCenterX,
                left = colLeft,
                right = colRight,
                nodeIds = colRealNodes.map { it.id }
            )
        }

        val graphBottom = config.padTop + maxColHeight

        // 6. Route forward edges through dummy waypoints & back-edges through bottom outer channel
        val routedEdges = ArrayList<DagRoutedEdge>(validEdges.size)

        for (edge in forwardEdges) {
            val fromBox = nodeBoxes[edge.fromId] ?: continue
            val toBox = nodeBoxes[edge.toId] ?: continue
            val cFrom = nodeColumns[edge.fromId] ?: 0
            val cTo = nodeColumns[edge.toId] ?: 0
            val chain = edgeDummyChain[edge.id].orEmpty()

            val waypoints = ArrayList<DagPoint>(2 + chain.size * 2)
            val startPt = DagPoint(fromBox.right, fromBox.centerY)
            val endPt = DagPoint(toBox.left, toBox.centerY)
            waypoints += startPt

            for ((idx, dummyId) in chain.withIndex()) {
                val colIdx = cFrom + 1 + idx
                val col = layoutColumns[colIdx]
                val dy = dummyMidY[dummyId] ?: startPt.y
                waypoints += DagPoint(col.left, dy)
                waypoints += DagPoint(col.right, dy)
            }
            waypoints += endPt

            val pillAnchor = computeForwardPillAnchor(waypoints)
            routedEdges += DagRoutedEdge(
                edge = edge,
                isBackEdge = false,
                fromColumn = cFrom,
                toColumn = cTo,
                waypoints = waypoints,
                pillAnchor = pillAnchor
            )
        }

        val backEdgesSorted = validEdges
            .filter { it.id in backEdgeIds }
            .sortedBy { abs((nodeColumns[it.fromId] ?: 0) - (nodeColumns[it.toId] ?: 0)) }

        for ((laneIdx, edge) in backEdgesSorted.withIndex()) {
            val fromBox = nodeBoxes[edge.fromId] ?: continue
            val toBox = nodeBoxes[edge.toId] ?: continue
            val cFrom = nodeColumns[edge.fromId] ?: 0
            val cTo = nodeColumns[edge.toId] ?: 0
            val channelY = graphBottom + config.backEdgeChannelGap + laneIdx * config.backEdgeLaneSpacing
            val startPt = DagPoint(fromBox.centerX, fromBox.bottom)
            val laneStart = DagPoint(fromBox.centerX, channelY)
            val laneEnd = DagPoint(toBox.centerX, channelY)
            val endPt = DagPoint(toBox.centerX, toBox.bottom)
            routedEdges += DagRoutedEdge(
                edge = edge,
                isBackEdge = true,
                fromColumn = cFrom,
                toColumn = cTo,
                waypoints = listOf(startPt, laneStart, laneEnd, endPt),
                pillAnchor = DagPoint((fromBox.centerX + toBox.centerX) * 0.5f, channelY),
                backEdgeLaneIndex = laneIdx
            )
        }

        val totalWidth = config.padX * 2f + colCount * config.nodeWidth + (colCount - 1).coerceAtLeast(0) * config.colGap
        val totalHeight = if (backEdgesSorted.isEmpty()) {
            graphBottom + config.padBottom
        } else {
            graphBottom + config.backEdgeChannelGap +
                (backEdgesSorted.size - 1) * config.backEdgeLaneSpacing +
                config.padBottom
        }

        return DagLayoutResult(
            columns = layoutColumns,
            nodeBoxes = nodeBoxes,
            nodeColumns = nodeColumns,
            routedEdges = routedEdges,
            backEdgeIds = backEdgeIds,
            dummyCount = dummyCounter,
            contentWidth = totalWidth,
            contentHeight = totalHeight,
            headerY = config.headerY
        )
    }

    /**
     * Counts how many forward edge segments intersect any non-endpoint real node box.
     * Used in unit tests to assert the zero-overlap geometric invariant.
     */
    fun countForwardEdgeCardCollisions(result: DagLayoutResult): Int {
        var collisions = 0
        for (routed in result.routedEdges) {
            if (routed.isBackEdge) continue
            val pts = routed.waypoints
            for (i in 0 until pts.lastIndex) {
                val a = pts[i]
                val b = pts[i + 1]
                for ((nodeId, box) in result.nodeBoxes) {
                    if (nodeId == routed.edge.fromId || nodeId == routed.edge.toId) continue
                    if (segmentIntersectsRect(a, b, box)) {
                        collisions++
                    }
                }
            }
        }
        return collisions
    }

    private fun segmentIntersectsRect(a: DagPoint, b: DagPoint, rect: DagRect): Boolean {
        val segMinX = min(a.x, b.x)
        val segMaxX = max(a.x, b.x)
        val segMinY = min(a.y, b.y)
        val segMaxY = max(a.y, b.y)
        // Quick AABB reject (strict interior overlap with 0.5px tolerance)
        if (segMaxX <= rect.left + 0.5f || segMinX >= rect.right - 0.5f) return false
        if (segMaxY <= rect.top + 0.5f || segMinY >= rect.bottom - 0.5f) return false

        // Sample along the horizontal-tangent cubic S-curve / segment
        val steps = 16
        val dx = (b.x - a.x) * 0.48f
        val isHorizontalPass = abs(a.y - b.y) < 0.01f
        for (s in 1 until steps) {
            val t = s.toFloat() / steps
            val pt = if (isHorizontalPass) {
                DagPoint(a.x + (b.x - a.x) * t, a.y)
            } else {
                val u = 1f - t
                val x = u * u * u * a.x +
                    3f * u * u * t * (a.x + dx) +
                    3f * u * t * t * (b.x - dx) +
                    t * t * t * b.x
                val y = u * u * u * a.y +
                    3f * u * u * t * a.y +
                    3f * u * t * t * b.y +
                    t * t * t * b.y
                DagPoint(x, y)
            }
            if (pt.x > rect.left + 0.5f && pt.x < rect.right - 0.5f &&
                pt.y > rect.top + 0.5f && pt.y < rect.bottom - 0.5f
            ) {
                return true
            }
        }
        return false
    }

    private fun breakCyclesSemantically(
        nodes: List<TemplateDagNode>,
        edges: List<TemplateDagEdge>
    ): Pair<List<TemplateDagEdge>, Set<String>> {
        val coreEdges = edges.filter {
            it.kind != ParamDependencyKind.FALLBACK && it.kind != ParamDependencyKind.DERIVES
        }
        val derivesEdges = edges.filter { it.kind == ParamDependencyKind.DERIVES }
        val fallbackEdges = edges.filter { it.kind == ParamDependencyKind.FALLBACK }

        val forwardEdges = ArrayList<TemplateDagEdge>(edges.size)
        val backEdgeIds = linkedSetOf<String>()
        val adj = HashMap<String, MutableList<String>>()

        // Tier 1: Core edges (`GUARDS`, `VAR_FLOW`, output links) — 3-color DFS starting from natural roots
        val coreAdj = HashMap<String, MutableList<TemplateDagEdge>>()
        val coreInDeg = HashMap<String, Int>()
        for (e in coreEdges) {
            coreAdj.getOrPut(e.fromId) { mutableListOf() }.add(e)
            coreInDeg[e.toId] = (coreInDeg[e.toId] ?: 0) + 1
        }
        val dfsRoots = nodes.sortedWith(
            compareBy<TemplateDagNode> { (coreInDeg[it.id] ?: 0) > 0 }
                .thenBy { it.layer.index }
        )
        val color = HashMap<String, Int>(nodes.size) // 0=WHITE, 1=GRAY, 2=BLACK

        fun dfs(u: String) {
            color[u] = 1
            for (e in coreAdj[u].orEmpty()) {
                val c = color[e.toId] ?: 0
                if (c == 1) {
                    backEdgeIds += e.id
                } else {
                    forwardEdges += e
                    adj.getOrPut(e.fromId) { mutableListOf() }.add(e.toId)
                    if (c == 0) dfs(e.toId)
                }
            }
            color[u] = 2
        }

        for (n in dfsRoots) {
            if ((color[n.id] ?: 0) == 0) dfs(n.id)
        }

        // Tier 2 (`DERIVES`) & Tier 3 (`FALLBACK`): add forward only if they do not close a cycle
        for (e in derivesEdges) {
            if (isReachable(adj, start = e.toId, target = e.fromId)) {
                backEdgeIds += e.id
            } else {
                forwardEdges += e
                adj.getOrPut(e.fromId) { mutableListOf() }.add(e.toId)
            }
        }
        for (e in fallbackEdges) {
            if (isReachable(adj, start = e.toId, target = e.fromId)) {
                backEdgeIds += e.id
            } else {
                forwardEdges += e
                adj.getOrPut(e.fromId) { mutableListOf() }.add(e.toId)
            }
        }

        return forwardEdges to backEdgeIds
    }

    private fun isReachable(
        adj: Map<String, List<String>>,
        start: String,
        target: String
    ): Boolean {
        if (start == target) return true
        val visited = HashSet<String>()
        val queue = ArrayDeque<String>()
        visited.add(start)
        queue.add(start)
        while (queue.isNotEmpty()) {
            val cur = queue.removeFirst()
            for (next in adj[cur].orEmpty()) {
                if (next == target) return true
                if (visited.add(next)) queue.add(next)
            }
        }
        return false
    }

    private fun assignTopologicalColumns(
        nodes: List<TemplateDagNode>,
        forwardEdges: List<TemplateDagEdge>
    ): Map<String, Int> {
        val inDegree = HashMap<String, Int>(nodes.size)
        val outAdj = HashMap<String, MutableList<String>>()
        for (n in nodes) inDegree[n.id] = 0
        for (e in forwardEdges) {
            outAdj.getOrPut(e.fromId) { mutableListOf() }.add(e.toId)
            inDegree[e.toId] = (inDegree[e.toId] ?: 0) + 1
        }

        val queue = ArrayDeque<String>()
        for (n in nodes) {
            if ((inDegree[n.id] ?: 0) == 0) queue.addLast(n.id)
        }

        val topoOrder = ArrayList<String>(nodes.size)
        while (queue.isNotEmpty()) {
            val u = queue.removeFirst()
            topoOrder += u
            for (v in outAdj[u].orEmpty()) {
                val nextDeg = (inDegree[v] ?: 0) - 1
                inDegree[v] = nextDeg
                if (nextDeg == 0) queue.addLast(v)
            }
        }

        val col = HashMap<String, Int>(nodes.size)
        for (n in nodes) col[n.id] = 0
        for (u in topoOrder) {
            val cu = col[u] ?: 0
            for (v in outAdj[u].orEmpty()) {
                val cv = col[v] ?: 0
                if (cv < cu + 1) col[v] = cu + 1
            }
        }

        // Pin all OUTPUT_TARGET nodes strictly to the rightmost column
        val outputNodes = nodes.filter { it.layer == TemplateDagLayer.OUTPUT_TARGET }
        if (outputNodes.isNotEmpty()) {
            val nonOutputs = nodes.filter { it.layer != TemplateDagLayer.OUTPUT_TARGET }
            val maxNonOutputCol = nonOutputs.maxOfOrNull { col[it.id] ?: 0 } ?: -1
            val outputCol = max(
                maxNonOutputCol + 1,
                outputNodes.maxOfOrNull { col[it.id] ?: 0 } ?: 0
            )
            for (n in outputNodes) {
                col[n.id] = outputCol
            }
        }
        return col
    }

    private fun runBarycenterOrdering(
        layerItems: Array<MutableList<LayerItem>>,
        preds: Map<String, List<String>>,
        succs: Map<String, List<String>>,
        sweeps: Int
    ) {
        val colCount = layerItems.size
        if (colCount <= 1) return

        val posInLayer = HashMap<String, Int>()
        fun refreshPositions(c: Int) {
            layerItems[c].forEachIndexed { idx, item -> posInLayer[item.id] = idx }
        }
        for (c in 0 until colCount) refreshPositions(c)

        repeat(sweeps) {
            // Forward sweep: order by average predecessor position
            for (c in 1 until colCount) {
                val items = layerItems[c]
                if (items.size > 1) {
                    val scored = items.mapIndexed { origIdx, item ->
                        val pList = preds[item.id].orEmpty()
                        val bary = if (pList.isNotEmpty()) {
                            pList.sumOf { (posInLayer[it] ?: origIdx).toDouble() } / pList.size
                        } else {
                            origIdx.toDouble()
                        }
                        Triple(item, bary, origIdx)
                    }.sortedWith(compareBy<Triple<LayerItem, Double, Int>> { it.second }.thenBy { it.third })
                    items.clear()
                    scored.forEach { items.add(it.first) }
                }
                refreshPositions(c)
            }

            // Backward sweep: order by average successor position
            for (c in (colCount - 2) downTo 0) {
                val items = layerItems[c]
                if (items.size > 1) {
                    val scored = items.mapIndexed { origIdx, item ->
                        val sList = succs[item.id].orEmpty()
                        val bary = if (sList.isNotEmpty()) {
                            sList.sumOf { (posInLayer[it] ?: origIdx).toDouble() } / sList.size
                        } else {
                            origIdx.toDouble()
                        }
                        Triple(item, bary, origIdx)
                    }.sortedWith(compareBy<Triple<LayerItem, Double, Int>> { it.second }.thenBy { it.third })
                    items.clear()
                    scored.forEach { items.add(it.first) }
                }
                refreshPositions(c)
            }
        }
    }

    private fun resolveColumnLabel(
        colIdx: Int,
        maxCol: Int,
        colRealNodes: List<TemplateDagNode>
    ): String {
        if (colRealNodes.any { it.layer == TemplateDagLayer.OUTPUT_TARGET }) {
            return "输出/子模板"
        }
        if (colIdx == 0) return "触发/输入参数"
        if (colRealNodes.isNotEmpty() && colRealNodes.all { it.layer == TemplateDagLayer.PAGE_VARIABLE }) {
            return "页面变量 #var"
        }
        if (colRealNodes.any { it.layer == TemplateDagLayer.PAGE_VARIABLE }) {
            return "变量/中间依赖"
        }
        return if (colIdx == maxCol || maxCol <= 2) {
            "受控/附属参数"
        } else {
            "第 ${colIdx + 1} 层依赖"
        }
    }

    private fun computeForwardPillAnchor(waypoints: List<DagPoint>): DagPoint {
        if (waypoints.size <= 2) {
            val a = waypoints.first()
            val b = waypoints.last()
            return DagPoint((a.x + b.x) * 0.5f, (a.y + b.y) * 0.5f)
        }
        // Pick midpoint of the middle inter-column gap segment (odd index step: 0->1, 2->3, ...)
        val gapSegmentIdx = ((waypoints.size / 2) / 2) * 2
        val a = waypoints[gapSegmentIdx.coerceIn(0, waypoints.lastIndex - 1)]
        val b = waypoints[(gapSegmentIdx + 1).coerceIn(1, waypoints.lastIndex)]
        return DagPoint((a.x + b.x) * 0.5f, (a.y + b.y) * 0.5f)
    }
}
