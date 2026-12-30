package cc.thbwiki.reader.data.template

import cc.thbwiki.reader.data.editor.TemplateParamInfo

/**
 * Pure Kotlin post-processing and report assembly helpers for [WikitextTemplateAnalyzer]:
 * TemplateData fusion, numbered family grouping, hex-color inference, variable-flow
 * transitive resolution, call-skeleton generation, and edge deduplication.
 */
internal object WikitextTemplateReportFinalizer {

    fun applyTemplateDataMetadata(tdParam: TemplateParamInfo, acc: ParamAccumulator) {
        acc.sources += TemplateMetadataSource.TEMPLATE_DATA
        if (tdParam.label.isNotBlank()) acc.label = tdParam.label
        if (tdParam.description.isNotBlank()) acc.description = tdParam.description
        if (!tdParam.defaultValue.isNullOrBlank()) {
            acc.defaultValue = tdParam.defaultValue
            acc.defaultValueConfidence = TemplateInferenceConfidence.CONFIRMED
        }
        if (!tdParam.example.isNullOrBlank()) acc.example = tdParam.example
        if (tdParam.type.isNotBlank()) {
            acc.rawTemplateDataType = tdParam.type
            mapTemplateDataTypeHint(tdParam.type)?.let { acc.typeHints += it }
        }
        if (tdParam.required) acc.tdRequired = true
        if (tdParam.suggested) acc.tdSuggested = true
        if (tdParam.deprecated) acc.isDeprecated = true
    }

    fun mergeAccumulatorInto(source: ParamAccumulator, target: ParamAccumulator) {
        target.sources.addAll(source.sources)
        target.aliases.addAll(source.aliases)
        target.enumValues.addAll(source.enumValues)
        target.typeHints.addAll(source.typeHints)
        target.smwProperties.addAll(source.smwProperties)
        target.relatedVariables.addAll(source.relatedVariables)
        if (target.defaultValue == null && source.defaultValue != null) {
            target.defaultValue = source.defaultValue
            target.defaultValueConfidence = source.defaultValueConfidence
        }
        if (target.description.isBlank()) target.description = source.description
        if (source.isList) {
            target.isList = true
            if (target.listDelimiter == null && source.listDelimiter != null) {
                target.listDelimiter = source.listDelimiter
                target.delimiterConfidence = source.delimiterConfidence
            }
        }
        if (source.isDeprecated) target.isDeprecated = true
        if (source.isDynamicExpanded) {
            target.isDynamicExpanded = true
            if (target.dynamicPattern == null) target.dynamicPattern = source.dynamicPattern
            if (target.dynamicDomain.isEmpty()) target.dynamicDomain.addAll(source.dynamicDomain)
        }
        if (source.isDynamicKey) {
            target.isDynamicKey = true
        }
    }

    fun finalizeParam(
        acc: ParamAccumulator,
        indexedGroupKey: String?
    ): InspectedTemplateParam {
        val necessity = when {
            acc.isDeprecated -> TemplateParamNecessity.DEPRECATED
            acc.tdRequired || acc.docRequired || acc.unconditionalNoDefault || acc.errorWhenEmpty ->
                TemplateParamNecessity.REQUIRED
            acc.tdSuggested -> TemplateParamNecessity.SUGGESTED
            acc.testedInCondition || (acc.seenInConditionalBranch && !acc.seenUnconditionally) ->
                TemplateParamNecessity.CONDITIONAL
            else -> TemplateParamNecessity.OPTIONAL
        }

        val overallConfidence = when {
            acc.isDynamicKey -> TemplateInferenceConfidence.UNKNOWN
            TemplateMetadataSource.TEMPLATE_DATA in acc.sources ||
                TemplateMetadataSource.DOC in acc.sources -> TemplateInferenceConfidence.CONFIRMED
            acc.isDynamicExpanded -> TemplateInferenceConfidence.INFERRED
            TemplateMetadataSource.WIKITEXT in acc.sources ||
                TemplateMetadataSource.LUA in acc.sources -> TemplateInferenceConfidence.CONFIRMED
            else -> TemplateInferenceConfidence.UNKNOWN
        }

        val necessityConfidence = when {
            acc.tdRequired || acc.tdSuggested || acc.isDeprecated || acc.docRequired || acc.errorWhenEmpty ->
                TemplateInferenceConfidence.CONFIRMED
            TemplateMetadataSource.TEMPLATE_DATA in acc.sources ->
                TemplateInferenceConfidence.CONFIRMED
            acc.seenInOpaqueParserFunction && !acc.seenOutsideOpaqueParserFunction ->
                TemplateInferenceConfidence.UNKNOWN
            acc.unconditionalNoDefault || acc.testedInCondition || acc.seenInConditionalBranch ->
                TemplateInferenceConfidence.INFERRED
            acc.hasPipeDefault && acc.seenOutsideOpaqueParserFunction ->
                TemplateInferenceConfidence.INFERRED
            TemplateMetadataSource.LUA in acc.sources && TemplateMetadataSource.WIKITEXT !in acc.sources ->
                TemplateInferenceConfidence.UNKNOWN
            else -> TemplateInferenceConfidence.INFERRED
        }

        if (acc.isList) {
            acc.typeHints += TemplateParamTypeHint.LIST
        }
        val cleanDefault = acc.defaultValue?.trim()
        if (cleanDefault != null && WikitextTemplateConstants.HEX_COLOR_REGEX.matches(cleanDefault)) {
            acc.typeHints += TemplateParamTypeHint.COLOR
        }

        return InspectedTemplateParam(
            name = acc.name,
            aliases = acc.aliases.toList(),
            label = acc.label,
            description = acc.description,
            necessity = necessity,
            isPositional = acc.isPositional,
            isDeprecated = acc.isDeprecated,
            isDynamicExpanded = acc.isDynamicExpanded,
            isDynamicKey = acc.isDynamicKey,
            dynamicPattern = acc.dynamicPattern,
            dynamicDomain = acc.dynamicDomain.toList(),
            indexedGroupKey = indexedGroupKey,
            defaultValue = acc.defaultValue,
            example = acc.example,
            enumValues = acc.enumValues.toList(),
            isList = acc.isList,
            listDelimiter = acc.listDelimiter,
            typeHints = acc.typeHints.toSet(),
            smwProperties = acc.smwProperties.toList(),
            relatedVariables = acc.relatedVariables.toList(),
            sources = acc.sources.toSet(),
            rawTemplateDataType = acc.rawTemplateDataType,
            confidence = overallConfidence,
            necessityConfidence = necessityConfidence,
            defaultValueConfidence = if (acc.defaultValue != null) acc.defaultValueConfidence else TemplateInferenceConfidence.UNKNOWN,
            delimiterConfidence = if (acc.listDelimiter != null) acc.delimiterConfidence else TemplateInferenceConfidence.UNKNOWN
        )
    }

    fun buildIndexedParamGroups(
        paramMap: Map<String, ParamAccumulator>
    ): List<TemplateIndexedParamGroup> {
        data class IndexedCandidate(
            val prefix: String,
            val suffix: String,
            val number: Int,
            val acc: ParamAccumulator
        )

        val buckets = linkedMapOf<Pair<String, String>, MutableList<IndexedCandidate>>()
        for (acc in paramMap.values) {
            if (acc.isPositional || acc.isDynamicKey) continue
            val m = WikitextTemplateConstants.NUMBERED_PARAM_REGEX.matchEntire(acc.name) ?: continue
            val prefix = m.groupValues[1]
            val num = m.groupValues[2].toIntOrNull() ?: continue
            val suffix = m.groupValues[3]
            if (prefix.isBlank()) continue
            buckets.getOrPut(prefix to suffix) { mutableListOf() } += IndexedCandidate(prefix, suffix, num, acc)
        }

        val groups = mutableListOf<TemplateIndexedParamGroup>()
        for ((keyPair, list) in buckets) {
            val sorted = list.distinctBy { it.number }.sortedBy { it.number }
            val anyDynamic = sorted.any { it.acc.isDynamicExpanded }
            if (sorted.size < 3 && !(anyDynamic && sorted.size >= 2)) continue
            val minN = sorted.first().number
            val maxN = sorted.last().number
            val (prefix, suffix) = keyPair
            val groupKey = "$prefix$minN..$maxN$suffix"
            groups += TemplateIndexedParamGroup(
                groupKey = groupKey,
                prefix = prefix,
                suffix = suffix,
                indices = sorted.map { it.number },
                memberNames = sorted.map { it.acc.name },
                isDynamicExpanded = anyDynamic,
                dynamicPattern = sorted.firstNotNullOfOrNull { it.acc.dynamicPattern }
            )
        }
        return groups
    }

    fun generateCallSkeleton(
        templateName: String,
        params: List<InspectedTemplateParam>,
        indexedGroups: List<TemplateIndexedParamGroup>
    ): String {
        val cleanTitle = templateName.ifBlank { "模板名" }
        val activeParams = params.filterNot { it.isDeprecated || it.isDynamicKey }
        if (activeParams.isEmpty()) {
            return "{{$cleanTitle}}"
        }

        val allPositional = activeParams.all { it.isPositional }
        if (allPositional && activeParams.size <= 4) {
            val args = activeParams
                .sortedBy { it.name.toIntOrNull() ?: Int.MAX_VALUE }
                .joinToString("|") { p -> p.label.ifBlank { "参数${p.name}" } }
            return "{{$cleanTitle|$args}}"
        }

        val groupByKey = indexedGroups.associateBy { it.groupKey }
        val emittedGroups = HashSet<String>()
        return buildString {
            append("{{").append(cleanTitle).append('\n')
            for (p in activeParams) {
                val grpKey = p.indexedGroupKey
                if (grpKey != null && grpKey in groupByKey) {
                    if (!emittedGroups.add(grpKey)) continue
                    val grp = groupByKey[grpKey]!!
                    val firstMember = grp.memberNames.firstOrNull() ?: p.name
                    append("| ").append(firstMember).append(" = ")
                    if (grp.memberNames.size > 1) {
                        append("<!-- ").append(grp.groupKey).append(" -->")
                    }
                    append('\n')
                } else {
                    append("| ").append(p.name).append(" = \n")
                }
            }
            append("}}")
        }
    }

    fun resolveTransitiveVarWriters(
        directWriters: Map<String, List<Pair<String, TemplateInferenceConfidence>>>,
        varToVar: Map<String, Set<String>>
    ): Map<String, List<Pair<String, TemplateInferenceConfidence>>> {
        val result = linkedMapOf<String, MutableMap<String, TemplateInferenceConfidence>>()
        for ((v, list) in directWriters) {
            val map = result.getOrPut(v) { linkedMapOf() }
            for ((p, conf) in list) {
                val prev = map[p]
                if (prev == null || confidenceRank(conf) > confidenceRank(prev)) {
                    map[p] = conf
                }
            }
        }
        repeat(4) {
            var changed = false
            for ((srcVar, targets) in varToVar) {
                val srcWriters = result[srcVar].orEmpty()
                if (srcWriters.isEmpty()) continue
                for (dstVar in targets) {
                    val dstMap = result.getOrPut(dstVar) { linkedMapOf() }
                    for ((p, conf) in srcWriters) {
                        val nextConf = minConfidence(conf, TemplateInferenceConfidence.INFERRED)
                        val prev = dstMap[p]
                        if (prev == null || confidenceRank(nextConf) > confidenceRank(prev)) {
                            dstMap[p] = nextConf
                            changed = true
                        }
                    }
                }
            }
            if (!changed) return@repeat
        }
        return result.mapValues { (_, m) -> m.entries.map { it.key to it.value } }
    }

    fun deduplicateAndSortDependencies(
        raw: List<ParamDependencyEdge>,
        aliasToPrimary: Map<String, String>,
        validParamNames: Set<String>,
        orderScore: Map<String, Int>
    ): List<ParamDependencyEdge> {
        if (raw.isEmpty()) return emptyList()
        val bestByKey = linkedMapOf<String, ParamDependencyEdge>()
        for (edge in raw) {
            val from = aliasToPrimary[edge.fromParam] ?: edge.fromParam
            val to = aliasToPrimary[edge.toParam] ?: edge.toParam
            if (from == to || from !in validParamNames || to !in validParamNames) continue
            val normalized = edge.copy(fromParam = from, toParam = to)
            val key = "$from->$to|${edge.kind.name}|${edge.viaVariable.orEmpty()}"
            val existing = bestByKey[key]
            if (existing == null || confidenceRank(normalized.confidence) > confidenceRank(existing.confidence)) {
                bestByKey[key] = normalized
            }
        }
        return bestByKey.values.sortedWith(
            compareBy<ParamDependencyEdge> { orderScore[it.fromParam] ?: Int.MAX_VALUE }
                .thenBy { it.kind.ordinal }
                .thenBy { orderScore[it.toParam] ?: Int.MAX_VALUE }
                .thenBy { it.viaVariable.orEmpty() }
        )
    }

    fun deduplicateDataFlowLinks(
        raw: List<TemplateDataFlowLink>,
        aliasToPrimary: Map<String, String>,
        validParamNames: Set<String>
    ): List<TemplateDataFlowLink> {
        if (raw.isEmpty()) return emptyList()
        val bestByKey = linkedMapOf<String, TemplateDataFlowLink>()
        for (link in raw) {
            val from = if (link.fromKind == TemplateFlowEndpointKind.PARAM) {
                val mapped = aliasToPrimary[link.fromName] ?: link.fromName
                if (mapped !in validParamNames) continue
                mapped
            } else link.fromName
            val to = if (link.toKind == TemplateFlowEndpointKind.PARAM) {
                val mapped = aliasToPrimary[link.toName] ?: link.toName
                if (mapped !in validParamNames) continue
                mapped
            } else link.toName
            val normalized = link.copy(fromName = from, toName = to)
            val key = "${link.fromKind.name}:$from->${link.toKind.name}:$to"
            val existing = bestByKey[key]
            if (existing == null || confidenceRank(normalized.confidence) > confidenceRank(existing.confidence)) {
                bestByKey[key] = normalized
            }
        }
        return bestByKey.values.toList()
    }

    fun confidenceRank(conf: TemplateInferenceConfidence): Int = when (conf) {
        TemplateInferenceConfidence.CONFIRMED -> 3
        TemplateInferenceConfidence.INFERRED -> 2
        TemplateInferenceConfidence.UNKNOWN -> 1
    }

    fun minConfidence(
        a: TemplateInferenceConfidence,
        b: TemplateInferenceConfidence
    ): TemplateInferenceConfidence = if (confidenceRank(a) <= confidenceRank(b)) a else b

    private fun mapTemplateDataTypeHint(rawType: String): TemplateParamTypeHint? = when (rawType.trim().lowercase()) {
        "number" -> TemplateParamTypeHint.NUMBER
        "date" -> TemplateParamTypeHint.DATE
        "wiki-file-name" -> TemplateParamTypeHint.FILE
        "wiki-page-name", "wiki-template-name", "wiki-user-name" -> TemplateParamTypeHint.WIKI_PAGE
        "url" -> TemplateParamTypeHint.URL
        "boolean" -> TemplateParamTypeHint.BOOLEAN
        "color" -> TemplateParamTypeHint.COLOR
        "string", "line", "content", "unbalanced-wikitext" -> TemplateParamTypeHint.STRING
        else -> null
    }
}
