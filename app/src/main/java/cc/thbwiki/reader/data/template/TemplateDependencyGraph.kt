package cc.thbwiki.reader.data.template

import androidx.compose.runtime.Immutable

/**
 * Pure-Kotlin dependency tree and 4-layer DAG projection helpers built on top of
 * [TemplateInspectionReport]. Completely Android-free and JVM-testable.
 */
enum class TemplateDagLayer(val index: Int, val label: String) {
    TRIGGER_PARAM(0, "触发/独立参数"),
    PAGE_VARIABLE(1, "页面变量 #var"),
    DEPENDENT_PARAM(2, "受控/附属参数"),
    OUTPUT_TARGET(3, "输出/模块")
}

@Immutable
data class ParamDependencyChildItem(
    val param: InspectedTemplateParam,
    val edge: ParamDependencyEdge,
    val depth: Int = 1,
    val group: TemplateIndexedParamGroup? = null,
    val groupMembers: List<InspectedTemplateParam> = emptyList()
) {
    val stableKey: String
        get() = if (group != null) "child_g_${group.groupKey}_${edge.kind.name}" else "child_p_${param.name}_${edge.kind.name}"
}

@Immutable
sealed interface ParamTreeEntry {
    val stableKey: String

    @Immutable
    data class DependencyCluster(
        val rootParam: InspectedTemplateParam,
        val rootGroup: TemplateIndexedParamGroup? = null,
        val rootGroupMembers: List<InspectedTemplateParam> = emptyList(),
        val children: List<ParamDependencyChildItem>
    ) : ParamTreeEntry {
        override val stableKey: String
            get() = if (rootGroup != null) "tree_g_${rootGroup.groupKey}" else "tree_p_${rootParam.name}"
    }

    @Immutable
    data class StandaloneParam(
        val param: InspectedTemplateParam
    ) : ParamTreeEntry {
        override val stableKey: String get() = "solo_p_${param.name}"
    }

    @Immutable
    data class StandaloneGroup(
        val group: TemplateIndexedParamGroup,
        val members: List<InspectedTemplateParam>
    ) : ParamTreeEntry {
        override val stableKey: String get() = "solo_g_${group.groupKey}"
    }
}

@Immutable
data class TemplateDagNode(
    val id: String,
    val label: String,
    val layer: TemplateDagLayer,
    val subtitle: String? = null,
    val isDeprecated: Boolean = false,
    val paramName: String? = null
)

@Immutable
data class TemplateDagEdge(
    val id: String,
    val fromId: String,
    val toId: String,
    val kind: ParamDependencyKind?,
    val label: String? = null,
    val confidence: TemplateInferenceConfidence = TemplateInferenceConfidence.CONFIRMED
)

@Immutable
data class TemplateDagGraph(
    val nodes: List<TemplateDagNode>,
    val edges: List<TemplateDagEdge>,
    val nodesByLayer: Map<TemplateDagLayer, List<TemplateDagNode>>
) {
    val isEmpty: Boolean get() = nodes.isEmpty() || edges.isEmpty()
}

@Immutable
data class TemplateDagFocusSet(
    val focusedNodeId: String,
    val upstreamNodeIds: Set<String>,
    val downstreamNodeIds: Set<String>,
    val highlightedEdgeIds: Set<String>
) {
    val allHighlightedNodeIds: Set<String>
        get() = upstreamNodeIds + downstreamNodeIds + focusedNodeId
}

object TemplateDependencyGraphBuilder {

    private const val MAX_DAG_NODES_PER_LAYER = 20
    private const val MAX_TREE_DEPTH = 2

    /**
     * Groups parameters into trigger/root cards with attached dependent children for the
     * 「参数」Tab dependency tree, collapsing numbered parameter families (`官网2..6`) cleanly
     * and guarding strictly against cycles.
     */
    fun buildParamTree(report: TemplateInspectionReport): List<ParamTreeEntry> {
        if (report.params.isEmpty()) return emptyList()

        val paramByName = report.params.associateBy { it.name }
        val groupMap = report.indexedGroups.associateBy { it.groupKey }
        val membersByGroup = report.params
            .filter { it.indexedGroupKey != null }
            .groupBy { it.indexedGroupKey!! }

        // Map each param to its canonical display unit key (`g:<groupKey>` or `p:<paramName>`)
        fun unitKeyOf(paramName: String): String {
            val gKey = paramByName[paramName]?.indexedGroupKey
            return if (gKey != null && gKey in groupMap) "g:$gKey" else "p:$paramName"
        }

        // Collapse edges onto display units (deduplicating repeated group-to-group edges like 官网2..6 -> 官网名称2..6)
        val unitOutgoing = linkedMapOf<String, MutableList<Pair<String, ParamDependencyEdge>>>()
        val unitIncomingCount = linkedMapOf<String, Int>()

        val seenUnitEdges = HashSet<String>()
        for (edge in report.dependencies) {
            if (edge.fromParam !in paramByName || edge.toParam !in paramByName) continue
            val fromUnit = unitKeyOf(edge.fromParam)
            val toUnit = unitKeyOf(edge.toParam)
            if (fromUnit == toUnit) continue
            val dedupKey = "$fromUnit->$toUnit|${edge.kind.name}|${edge.viaVariable.orEmpty()}"
            if (!seenUnitEdges.add(dedupKey)) continue
            unitOutgoing.getOrPut(fromUnit) { mutableListOf() }.add(toUnit to edge)
            unitIncomingCount[toUnit] = (unitIncomingCount[toUnit] ?: 0) + 1
        }

        // Preserve original parameter ordering of display units
        val orderedUnits = mutableListOf<String>()
        val seenUnits = HashSet<String>()
        for (p in report.params) {
            val u = unitKeyOf(p.name)
            if (seenUnits.add(u)) orderedUnits += u
        }

        if (unitOutgoing.isEmpty()) {
            return orderedUnits.mapNotNull { u -> buildStandaloneEntry(u, paramByName, groupMap, membersByGroup) }
        }

        // Identify roots: units with outgoing edges and zero incoming edges (plus cycle-breakers if all have incoming)
        val rootUnits = linkedSetOf<String>()
        for (u in orderedUnits) {
            if (unitOutgoing[u].orEmpty().isNotEmpty() && (unitIncomingCount[u] ?: 0) == 0) {
                rootUnits += u
            }
        }
        // Handle pure cycle components where every node with outgoing edges also has an incoming edge
        val reachableFromRoots = HashSet<String>()
        fun markReachable(start: String) {
            val queue = ArrayDeque<String>()
            if (reachableFromRoots.add(start)) queue.add(start)
            while (queue.isNotEmpty()) {
                val cur = queue.removeFirst()
                for ((next, _) in unitOutgoing[cur].orEmpty()) {
                    if (reachableFromRoots.add(next)) queue.add(next)
                }
            }
        }
        rootUnits.forEach(::markReachable)
        for (u in orderedUnits) {
            if (unitOutgoing[u].orEmpty().isNotEmpty() && u !in reachableFromRoots) {
                rootUnits += u
                markReachable(u)
            }
        }

        val claimedUnits = HashSet<String>()
        val clusterByRoot = linkedMapOf<String, ParamTreeEntry.DependencyCluster>()

        for (rootUnit in rootUnits) {
            val children = mutableListOf<ParamDependencyChildItem>()
            val visitedInTree = hashSetOf(rootUnit)

            fun expand(parentUnit: String, depth: Int) {
                if (depth > MAX_TREE_DEPTH) return
                for ((childUnit, edge) in unitOutgoing[parentUnit].orEmpty()) {
                    if (!visitedInTree.add(childUnit)) continue
                    val childItem = buildChildItem(
                        unitKey = childUnit,
                        edge = edge,
                        depth = depth,
                        paramByName = paramByName,
                        groupMap = groupMap,
                        membersByGroup = membersByGroup
                    ) ?: continue
                    children += childItem
                    claimedUnits += childUnit
                    // Only nest depth-2 children if they are not themselves promoted to independent top-level roots
                    if (depth < MAX_TREE_DEPTH && childUnit !in rootUnits) {
                        expand(childUnit, depth + 1)
                    }
                }
            }

            expand(rootUnit, depth = 1)
            if (children.isNotEmpty()) {
                claimedUnits += rootUnit
                val cluster = buildClusterEntry(
                    rootUnit = rootUnit,
                    children = children,
                    paramByName = paramByName,
                    groupMap = groupMap,
                    membersByGroup = membersByGroup
                )
                if (cluster != null) {
                    clusterByRoot[rootUnit] = cluster
                }
            }
        }

        // Emit clusters first (in original parameter order), then standalone entries
        val clusters = orderedUnits.mapNotNull { clusterByRoot[it] }
        val standalones = orderedUnits
            .filter { it !in claimedUnits }
            .mapNotNull { buildStandaloneEntry(it, paramByName, groupMap, membersByGroup) }

        return clusters + standalones
    }

    private fun buildClusterEntry(
        rootUnit: String,
        children: List<ParamDependencyChildItem>,
        paramByName: Map<String, InspectedTemplateParam>,
        groupMap: Map<String, TemplateIndexedParamGroup>,
        membersByGroup: Map<String, List<InspectedTemplateParam>>
    ): ParamTreeEntry.DependencyCluster? {
        return if (rootUnit.startsWith("g:")) {
            val gKey = rootUnit.removePrefix("g:")
            val grp = groupMap[gKey] ?: return null
            val members = membersByGroup[gKey].orEmpty()
            val rep = members.firstOrNull() ?: return null
            ParamTreeEntry.DependencyCluster(
                rootParam = rep,
                rootGroup = grp,
                rootGroupMembers = members,
                children = children
            )
        } else {
            val param = paramByName[rootUnit.removePrefix("p:")] ?: return null
            ParamTreeEntry.DependencyCluster(
                rootParam = param,
                children = children
            )
        }
    }

    private fun buildChildItem(
        unitKey: String,
        edge: ParamDependencyEdge,
        depth: Int,
        paramByName: Map<String, InspectedTemplateParam>,
        groupMap: Map<String, TemplateIndexedParamGroup>,
        membersByGroup: Map<String, List<InspectedTemplateParam>>
    ): ParamDependencyChildItem? {
        return if (unitKey.startsWith("g:")) {
            val gKey = unitKey.removePrefix("g:")
            val grp = groupMap[gKey] ?: return null
            val members = membersByGroup[gKey].orEmpty()
            val rep = members.firstOrNull() ?: return null
            ParamDependencyChildItem(
                param = rep,
                edge = edge,
                depth = depth,
                group = grp,
                groupMembers = members
            )
        } else {
            val param = paramByName[unitKey.removePrefix("p:")] ?: return null
            ParamDependencyChildItem(
                param = param,
                edge = edge,
                depth = depth
            )
        }
    }

    private fun buildStandaloneEntry(
        unitKey: String,
        paramByName: Map<String, InspectedTemplateParam>,
        groupMap: Map<String, TemplateIndexedParamGroup>,
        membersByGroup: Map<String, List<InspectedTemplateParam>>
    ): ParamTreeEntry? {
        return if (unitKey.startsWith("g:")) {
            val gKey = unitKey.removePrefix("g:")
            val grp = groupMap[gKey] ?: return null
            val members = membersByGroup[gKey].orEmpty()
            if (members.isEmpty()) null else ParamTreeEntry.StandaloneGroup(grp, members)
        } else {
            val param = paramByName[unitKey.removePrefix("p:")] ?: return null
            ParamTreeEntry.StandaloneParam(param)
        }
    }

    /**
     * Builds the 4-layer DAG (`触发/独立参数 -> 页面变量 #var -> 受控/附属参数 -> 输出/子模板`)
     * for the 「结构」Tab Canvas topology diagram.
     */
    fun buildLayeredDag(report: TemplateInspectionReport): TemplateDagGraph {
        val paramByName = report.params.associateBy { it.name }
        val groupMap = report.indexedGroups.associateBy { it.groupKey }

        fun paramNodeKey(paramName: String): String {
            val gKey = paramByName[paramName]?.indexedGroupKey
            return if (gKey != null && gKey in groupMap) "param_g:$gKey" else "param:$paramName"
        }

        fun paramNodeLabel(paramName: String): String {
            val gKey = paramByName[paramName]?.indexedGroupKey
            return if (gKey != null && gKey in groupMap) gKey else paramName
        }

        fun paramNodeDeprecated(paramName: String): Boolean {
            val p = paramByName[paramName] ?: return false
            val gKey = p.indexedGroupKey
            if (gKey != null && gKey in groupMap) {
                val members = report.params.filter { it.indexedGroupKey == gKey }
                return members.isNotEmpty() && members.all { it.isDeprecated }
            }
            return p.isDeprecated
        }

        val incomingParamNodes = HashSet<String>()
        val outgoingParamNodes = HashSet<String>()
        for (edge in report.dependencies) {
            if (edge.fromParam !in paramByName || edge.toParam !in paramByName) continue
            val fromId = paramNodeKey(edge.fromParam)
            val toId = paramNodeKey(edge.toParam)
            if (fromId != toId) {
                outgoingParamNodes += fromId
                incomingParamNodes += toId
            }
        }

        val nodes = linkedMapOf<String, TemplateDagNode>()
        val edges = mutableListOf<TemplateDagEdge>()
        val seenEdgeIds = HashSet<String>()

        fun addParamNode(paramName: String, forceDependent: Boolean = false): String? {
            if (paramName !in paramByName) return null
            val id = paramNodeKey(paramName)
            if (id in nodes) return id
            val layer = if (forceDependent || (id in incomingParamNodes && id !in outgoingParamNodes)) {
                TemplateDagLayer.DEPENDENT_PARAM
            } else if (id in incomingParamNodes) {
                // Parameter that both receives and emits dependencies -> place in DEPENDENT_PARAM
                TemplateDagLayer.DEPENDENT_PARAM
            } else {
                TemplateDagLayer.TRIGGER_PARAM
            }
            val currentCount = nodes.values.count { it.layer == layer }
            if (currentCount >= MAX_DAG_NODES_PER_LAYER) return null
            nodes[id] = TemplateDagNode(
                id = id,
                label = paramNodeLabel(paramName),
                layer = layer,
                isDeprecated = paramNodeDeprecated(paramName),
                paramName = paramName
            )
            return id
        }

        fun addVarNode(varName: String): String? {
            val clean = varName.trim()
            if (clean.isEmpty()) return null
            val id = "var:$clean"
            if (id in nodes) return id
            if (nodes.values.count { it.layer == TemplateDagLayer.PAGE_VARIABLE } >= MAX_DAG_NODES_PER_LAYER) {
                return null
            }
            nodes[id] = TemplateDagNode(
                id = id,
                label = "#var:$clean",
                layer = TemplateDagLayer.PAGE_VARIABLE,
                subtitle = "页面变量"
            )
            return id
        }

        fun addOutputNode(kind: TemplateFlowEndpointKind, name: String): String? {
            val clean = name.trim()
            if (clean.isEmpty()) return null
            val prefix = when (kind) {
                TemplateFlowEndpointKind.SUBTEMPLATE -> "tpl:"
                TemplateFlowEndpointKind.SMW_PROPERTY -> "smw:"
                TemplateFlowEndpointKind.LUA_MODULE -> "lua:"
                else -> "out:"
            }
            val id = "$prefix$clean"
            if (id in nodes) return id
            if (nodes.values.count { it.layer == TemplateDagLayer.OUTPUT_TARGET } >= MAX_DAG_NODES_PER_LAYER) {
                return null
            }
            val display = when (kind) {
                TemplateFlowEndpointKind.SUBTEMPLATE -> "{{$clean}}"
                TemplateFlowEndpointKind.SMW_PROPERTY -> "[[$clean::]]"
                TemplateFlowEndpointKind.LUA_MODULE -> "#invoke:$clean"
                else -> clean
            }
            val sub = when (kind) {
                TemplateFlowEndpointKind.SUBTEMPLATE -> "子模板"
                TemplateFlowEndpointKind.SMW_PROPERTY -> "SMW 属性"
                TemplateFlowEndpointKind.LUA_MODULE -> "Lua 模块"
                else -> "输出"
            }
            nodes[id] = TemplateDagNode(
                id = id,
                label = display,
                layer = TemplateDagLayer.OUTPUT_TARGET,
                subtitle = sub
            )
            return id
        }

        fun addEdge(
            fromId: String?,
            toId: String?,
            kind: ParamDependencyKind?,
            label: String? = null,
            confidence: TemplateInferenceConfidence = TemplateInferenceConfidence.CONFIRMED
        ) {
            if (fromId == null || toId == null || fromId == toId) return
            val edgeId = "$fromId->$toId|${kind?.name ?: "FLOW"}|${label.orEmpty()}"
            if (!seenEdgeIds.add(edgeId)) return
            edges += TemplateDagEdge(
                id = edgeId,
                fromId = fromId,
                toId = toId,
                kind = kind,
                label = label,
                confidence = confidence
            )
        }

        // 1. Add parameter-to-parameter dependency edges
        for (dep in report.dependencies) {
            if (dep.fromParam !in paramByName || dep.toParam !in paramByName) continue
            val fromId = addParamNode(dep.fromParam)
            val toId = addParamNode(dep.toParam, forceDependent = true)
            if (dep.kind == ParamDependencyKind.VAR_FLOW && !dep.viaVariable.isNullOrBlank()) {
                val varId = addVarNode(dep.viaVariable)
                if (varId != null) {
                    addEdge(fromId, varId, ParamDependencyKind.VAR_FLOW, "#var:${dep.viaVariable}", dep.confidence)
                    addEdge(varId, toId, ParamDependencyKind.VAR_FLOW, "#var:${dep.viaVariable}", dep.confidence)
                } else {
                    addEdge(fromId, toId, ParamDependencyKind.VAR_FLOW, "#var:${dep.viaVariable}", dep.confidence)
                }
            } else {
                addEdge(
                    fromId = fromId,
                    toId = toId,
                    kind = dep.kind,
                    label = dep.viaConstruct?.takeIf { dep.kind == ParamDependencyKind.DERIVES },
                    confidence = dep.confidence
                )
            }
        }

        // 2. Add explicit cross-layer data flows (Param -> Var, Var -> Subtemplate, Param -> Subtemplate)
        for (link in report.dataFlowLinks) {
            when {
                link.fromKind == TemplateFlowEndpointKind.PARAM && link.toKind == TemplateFlowEndpointKind.VARIABLE -> {
                    val pId = addParamNode(link.fromName)
                    val vId = addVarNode(link.toName)
                    addEdge(pId, vId, ParamDependencyKind.VAR_FLOW, "#var:${link.toName}", link.confidence)
                }
                link.fromKind == TemplateFlowEndpointKind.VARIABLE && link.toKind == TemplateFlowEndpointKind.SUBTEMPLATE -> {
                    val vId = addVarNode(link.fromName)
                    val tId = addOutputNode(TemplateFlowEndpointKind.SUBTEMPLATE, link.toName)
                    addEdge(vId, tId, ParamDependencyKind.VAR_FLOW, "#var:${link.fromName}", link.confidence)
                }
                link.fromKind == TemplateFlowEndpointKind.PARAM && link.toKind == TemplateFlowEndpointKind.SUBTEMPLATE -> {
                    val pId = addParamNode(link.fromName)
                    val tId = addOutputNode(TemplateFlowEndpointKind.SUBTEMPLATE, link.toName)
                    addEdge(pId, tId, null, null, link.confidence)
                }
                link.fromKind == TemplateFlowEndpointKind.VARIABLE && link.toKind == TemplateFlowEndpointKind.LUA_MODULE -> {
                    val vId = addVarNode(link.fromName)
                    val lId = addOutputNode(TemplateFlowEndpointKind.LUA_MODULE, link.toName)
                    addEdge(vId, lId, ParamDependencyKind.VAR_FLOW, "#var:${link.fromName}", link.confidence)
                }
                link.fromKind == TemplateFlowEndpointKind.PARAM && link.toKind == TemplateFlowEndpointKind.LUA_MODULE -> {
                    val pId = addParamNode(link.fromName)
                    val lId = addOutputNode(TemplateFlowEndpointKind.LUA_MODULE, link.toName)
                    addEdge(pId, lId, null, null, link.confidence)
                }
            }
        }

        // 3. Connect SMW properties with source params into Layer 3
        for (smw in report.smwProperties) {
            if (smw.sourceParams.isEmpty()) continue
            val smwId = addOutputNode(TemplateFlowEndpointKind.SMW_PROPERTY, smw.propertyName) ?: continue
            for (srcParam in smw.sourceParams) {
                val pId = addParamNode(srcParam) ?: continue
                addEdge(pId, smwId, null, null, TemplateInferenceConfidence.CONFIRMED)
            }
        }

        // Prune any orphan nodes that ended up without incident edges (keeps diagram clean)
        val connectedIds = HashSet<String>(edges.size * 2)
        for (e in edges) {
            connectedIds += e.fromId
            connectedIds += e.toId
        }
        val activeNodes = nodes.values.filter { it.id in connectedIds }
        val byLayer = TemplateDagLayer.entries.associateWith { layer ->
            activeNodes.filter { it.layer == layer }
        }

        return TemplateDagGraph(
            nodes = activeNodes,
            edges = edges.filter { it.fromId in connectedIds && it.toId in connectedIds },
            nodesByLayer = byLayer
        )
    }

    /**
     * Computes full upstream triggers and downstream affected nodes/edges via bidirectional BFS
     * from [focusedNodeId], safe against cycles.
     */
    fun computeFocusHighlight(
        graph: TemplateDagGraph,
        focusedNodeId: String
    ): TemplateDagFocusSet {
        if (graph.nodes.none { it.id == focusedNodeId }) {
            return TemplateDagFocusSet(focusedNodeId, emptySet(), emptySet(), emptySet())
        }
        val outgoing = HashMap<String, MutableList<TemplateDagEdge>>()
        val incoming = HashMap<String, MutableList<TemplateDagEdge>>()
        for (e in graph.edges) {
            outgoing.getOrPut(e.fromId) { mutableListOf() }.add(e)
            incoming.getOrPut(e.toId) { mutableListOf() }.add(e)
        }

        val upstream = LinkedHashSet<String>()
        val downstream = LinkedHashSet<String>()
        val highlightedEdges = LinkedHashSet<String>()

        // Upstream BFS
        val upQueue = ArrayDeque<String>()
        upQueue.add(focusedNodeId)
        val upVisited = hashSetOf(focusedNodeId)
        while (upQueue.isNotEmpty()) {
            val cur = upQueue.removeFirst()
            for (edge in incoming[cur].orEmpty()) {
                highlightedEdges += edge.id
                if (upVisited.add(edge.fromId)) {
                    upstream += edge.fromId
                    upQueue.add(edge.fromId)
                }
            }
        }

        // Downstream BFS
        val downQueue = ArrayDeque<String>()
        downQueue.add(focusedNodeId)
        val downVisited = hashSetOf(focusedNodeId)
        while (downQueue.isNotEmpty()) {
            val cur = downQueue.removeFirst()
            for (edge in outgoing[cur].orEmpty()) {
                highlightedEdges += edge.id
                if (downVisited.add(edge.toId)) {
                    downstream += edge.toId
                    downQueue.add(edge.toId)
                }
            }
        }

        return TemplateDagFocusSet(
            focusedNodeId = focusedNodeId,
            upstreamNodeIds = upstream,
            downstreamNodeIds = downstream,
            highlightedEdgeIds = highlightedEdges
        )
    }
}
