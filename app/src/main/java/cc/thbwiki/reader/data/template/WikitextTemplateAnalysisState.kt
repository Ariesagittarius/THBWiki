package cc.thbwiki.reader.data.template

/**
 * Shared accumulator state, walk context, and parameter/array resolution utilities for
 * [WikitextTemplateAnalyzer]. Pure Kotlin, zero Android dependencies.
 */
internal object WikitextTemplateConstants {
    val POSITIONAL_INDEX_REGEX = Regex("""^[1-9]\d*$""")
    val NUMBERED_PARAM_REGEX = Regex("""^(.+?)(\d+)([^0-9]*)$""")
    val HEX_COLOR_REGEX = Regex("""^#(?:[0-9A-Fa-f]{3}|[0-9A-Fa-f]{6}|[0-9A-Fa-f]{8})$""")

    const val MAX_DYNAMIC_EXPANSION_VALUES = 50
    const val MAX_AST_DEPTH = 48

    val MAGIC_WORD_NAMES = setOf(
        "!", "=", "(", ")", "!-", "!!",
        "PAGENAME", "PAGENAMEE", "PAGENAMEH",
        "FULLPAGENAME", "FULLPAGENAMEE", "FULLPAGENAMEH",
        "BASEPAGENAME", "BASEPAGENAMEE", "BASEPAGENAMEH",
        "SUBPAGENAME", "SUBPAGENAMEE", "SUBPAGENAMEH",
        "ROOTPAGENAME", "ROOTPAGENAMEE", "ROOTPAGENAMEH",
        "TALKPAGENAME", "TALKPAGENAMEH",
        "SUBJECTPAGENAME", "SUBJECTPAGENAMEH",
        "CREATEUSER",
        "NAMESPACE", "NAMESPACEE", "NAMESPACENUMBER", "TALKSPACE", "SUBJECTSPACE",
        "SITENAME", "SERVER", "SERVERNAME", "SCRIPTPATH", "STYLEPATH",
        "CURRENTYEAR", "CURRENTMONTH", "CURRENTMONTH1", "CURRENTMONTHNAME",
        "CURRENTDAY", "CURRENTDAY2", "CURRENTDOW", "CURRENTTIME", "CURRENTHOUR",
        "CURRENTTIMESTAMP", "LOCALYEAR", "LOCALMONTH", "LOCALDAY", "LOCALTIME",
        "REVISIONID", "REVISIONDAY", "REVISIONMONTH", "REVISIONYEAR", "REVISIONUSER",
        "NUMBEROFPAGES", "NUMBEROFARTICLES", "NUMBEROFFILES", "NUMBEROFEDITS",
        "NUMBEROFUSERS", "NUMBEROFACTIVEUSERS", "CONTENTLANGUAGE", "DIRECTIONMARK"
    )

    /**
     * Standard MediaWiki pure formatting/navigation parser functions that do not carry
     * custom THBWiki control-flow semantics.
     */
    val STANDARD_PASSTHROUGH_FUNCTIONS = setOf(
        "lc", "uc", "lcfirst", "ucfirst", "urlencode", "urldecode", "anchorencode",
        "ns", "nse", "localurl", "localurle", "fullurl", "fullurle", "canonicalurl", "canonicalurle",
        "filepath", "formatnum", "formatdate", "color",
        "padleft", "padright", "plural", "grammar", "gender", "int",
        "pagesincategory", "pagesize", "protectionlevel", "defaultsort", "displaytitle",
        "subst", "safesubst", "msgnw", "msg", "raw", "special", "speciale",
        "pagename", "pagenamee", "fullpagename", "fullpagenamee",
        "basepagename", "basepagenamee", "subpagename", "subpagenamee",
        "rootpagename", "rootpagenamee", "talkpagename", "talkpagenamee",
        "subjectpagename", "subjectpagenamee", "namespace", "namespacee",
        "namespacenumber", "talkspace", "subjectspace",
        "#titleparts", "#rel2abs", "#tag", "#len", "#pos", "#rpos", "#sub", "#count", "#replace", "#explode"
    )

    /**
     * Known THBWiki formatting/utility parser functions whose inner parameter references
     * remain structurally transparent (never downgraded as opaque).
     */
    val KNOWN_THBWIKI_UTILITY_FUNCTIONS = setOf(
        "#inoutro", "#regex", "#regex_var", "#trimall", "#htmlencode", "#htmldecode",
        "#stringunique", "#romaji", "#cnrconvert", "#convertspec",
        "#durformat", "#dursum", "#addlink", "#link"
    )

    /**
     * Known non-opaque parser functions whose parameter-to-value computation can legitimately
     * produce a `DERIVES` dependency when computing a parameter's default or branch output.
     */
    val KNOWN_DERIVATION_FUNCTIONS = setOf(
        "#expr", "#ifexpr", "#switch", "#if", "#ifeq", "#ifexist", "#iferror",
        "#time", "#timel", "formatnum", "lc", "uc", "lcfirst", "ucfirst",
        "padleft", "padright", "plural", "#len", "#pos", "#rpos", "#sub",
        "#count", "#replace", "#explode", "#titleparts", "#rel2abs", "urlencode", "urldecode",
        "#inoutro", "#regex", "#trimall", "#htmlencode", "#htmldecode", "#cnrconvert", "#durformat"
    )

    val HIGH_CONFIDENCE_DERIVATION_FUNCTIONS = setOf("#expr", "#ifexpr", "#switch")

    val PARAM_META_KEYS = setOf("err", "error", "cat", "category", "msg", "message", "prefix")
    val PARAM_MODE_TOKENS = setOf("&", "$")

    fun classifyParserFunction(funcName: String): TemplateParserFunctionCategory = when (funcName.lowercase()) {
        "#if", "#ifeq", "#ifexpr", "#ifexist", "#iferror", "#switch", "#param", "#rawparam" ->
            TemplateParserFunctionCategory.CONTROL
        "#var", "#vardefine", "#vardefineecho", "#var_final", "#varexists" ->
            TemplateParserFunctionCategory.VARIABLE
        "#arraymap", "#multimap", "#countmap", "#multitem", "#arraydefine", "#arrayprint",
        "#arrayindex", "#arraysize", "#arraysearch", "#arraydiff", "#arraymerge",
        "#arrayintersect", "#arrayunion", "#arrayunique", "#arraysort", "#arrayslice", "#arrayreset" ->
            TemplateParserFunctionCategory.LOOP
        "#set", "#subobject", "#ask", "#show", "#declare", "#concept", "#info", "#set_recurring_event" ->
            TemplateParserFunctionCategory.SMW
        "#invoke" ->
            TemplateParserFunctionCategory.LUA
        "color", "#tag", "displaytitle", "defaultsort" ->
            TemplateParserFunctionCategory.STYLE
        else -> {
            val lower = funcName.lowercase()
            if (lower in STANDARD_PASSTHROUGH_FUNCTIONS ||
                lower in KNOWN_THBWIKI_UTILITY_FUNCTIONS ||
                lower in KNOWN_DERIVATION_FUNCTIONS
            ) {
                TemplateParserFunctionCategory.UTILITY
            } else {
                TemplateParserFunctionCategory.OTHER
            }
        }
    }
}

internal data class ParserFunctionAccumulator(
    val name: String,
    val hasHash: Boolean,
    val category: TemplateParserFunctionCategory,
    var callCount: Int = 0,
    var sampleFirstArg: String? = null,
    var isKnown: Boolean = true
)

internal data class ParamAccumulator(
    val name: String,
    val aliases: MutableSet<String> = linkedSetOf(),
    var label: String = "",
    var description: String = "",
    var isPositional: Boolean = WikitextTemplateConstants.POSITIONAL_INDEX_REGEX.matches(name),
    var isDeprecated: Boolean = false,
    var isDynamicExpanded: Boolean = false,
    var isDynamicKey: Boolean = false,
    var dynamicPattern: String? = null,
    val dynamicDomain: MutableList<String> = mutableListOf(),
    var defaultValue: String? = null,
    var defaultValueConfidence: TemplateInferenceConfidence = TemplateInferenceConfidence.UNKNOWN,
    var example: String? = null,
    val enumValues: MutableSet<String> = linkedSetOf(),
    var isList: Boolean = false,
    var listDelimiter: String? = null,
    var delimiterConfidence: TemplateInferenceConfidence = TemplateInferenceConfidence.UNKNOWN,
    val typeHints: MutableSet<TemplateParamTypeHint> = linkedSetOf(),
    val smwProperties: MutableSet<String> = linkedSetOf(),
    val relatedVariables: MutableSet<String> = linkedSetOf(),
    val sources: MutableSet<TemplateMetadataSource> = linkedSetOf(),
    var rawTemplateDataType: String? = null,
    // Inference flags
    var tdRequired: Boolean = false,
    var tdSuggested: Boolean = false,
    var docRequired: Boolean = false,
    var unconditionalNoDefault: Boolean = false,
    var errorWhenEmpty: Boolean = false,
    var hasPipeDefault: Boolean = false,
    var testedInCondition: Boolean = false,
    var seenInConditionalBranch: Boolean = false,
    var seenUnconditionally: Boolean = false,
    var seenInOpaqueParserFunction: Boolean = false,
    var seenOutsideOpaqueParserFunction: Boolean = false
)

internal data class VariableAccumulator(
    var readCount: Int = 0,
    var writeCount: Int = 0,
    val sources: MutableSet<TemplateMetadataSource> = linkedSetOf()
)

internal data class ArrayMapBinding(
    val placeholder: String,
    val staticValues: List<String>,
    val sourceParam: String?,
    val rangeHint: String? = null
)

internal data class WalkContext(
    val guardedParams: Set<String> = emptySet(),
    val immediateGuardParams: Set<String> = emptySet(),
    val immediateGuardConstruct: String? = null,
    val immediateGuardVars: Set<String> = emptySet(),
    val insideConditionalBranch: Boolean = false,
    val insideOpaqueParserFunction: Boolean = false,
    val arrayBindings: List<ArrayMapBinding> = emptyList(),
    val depth: Int = 0
)

internal data class VarReaderRecord(
    val paramName: String,
    val construct: String?,
    val confidence: TemplateInferenceConfidence
)

internal class TemplateAnalysisSession(
    val normalizedLuaMap: Map<String, String>
) {
    val paramMap = linkedMapOf<String, ParamAccumulator>()
    val varMap = linkedMapOf<String, VariableAccumulator>()
    val subtemplateCounts = linkedMapOf<String, Int>()
    val parserFunctionMap = linkedMapOf<String, ParserFunctionAccumulator>()
    val luaInvocations = mutableListOf<TemplateLuaInvocation>()
    val arrayLoops = mutableListOf<TemplateArrayLoopInfo>()
    val dynamicFamilies = linkedMapOf<String, TemplateDynamicParamFamily>()
    val smwPropMap = linkedMapOf<String, Pair<MutableSet<String>, Boolean>>()
    val arrayKeyToParam = linkedMapOf<String, String>()
    val arrayKeyToStaticItems = linkedMapOf<String, List<String>>()
    val unknownParserFunctions = linkedSetOf<String>()
    val rawDependencies = mutableListOf<ParamDependencyEdge>()
    val rawDataFlowLinks = mutableListOf<TemplateDataFlowLink>()
    val varWriters = linkedMapOf<String, MutableList<Pair<String, TemplateInferenceConfidence>>>()
    val varReaders = linkedMapOf<String, MutableList<VarReaderRecord>>()
    val varToVar = linkedMapOf<String, MutableSet<String>>()

    fun recordParserFunction(
        funcName: String,
        sampleFirstArg: String? = null,
        isKnown: Boolean = true
    ) {
        val clean = funcName.trim().lowercase()
        if (clean.isEmpty()) return
        val acc = parserFunctionMap.getOrPut(clean) {
            ParserFunctionAccumulator(
                name = clean,
                hasHash = clean.startsWith("#"),
                category = WikitextTemplateConstants.classifyParserFunction(clean),
                isKnown = isKnown
            )
        }
        acc.callCount++
        if (!isKnown) acc.isKnown = false
        if (acc.sampleFirstArg == null && !sampleFirstArg.isNullOrBlank()) {
            acc.sampleFirstArg = sampleFirstArg.trim().take(24)
        }
    }

    fun touchParam(name: String, source: TemplateMetadataSource): ParamAccumulator? {
        val clean = name.trim()
        if (clean.isEmpty() || clean.length > 96 || clean.contains('\n')) return null
        if (clean.contains("{{") || clean.contains("}}")) return null
        val acc = paramMap.getOrPut(clean) { ParamAccumulator(name = clean) }
        acc.sources += source
        return acc
    }

    fun recordDependency(
        fromParam: String,
        toParam: String,
        kind: ParamDependencyKind,
        viaVariable: String? = null,
        viaConstruct: String? = null,
        confidence: TemplateInferenceConfidence = TemplateInferenceConfidence.CONFIRMED
    ) {
        val from = fromParam.trim()
        val to = toParam.trim()
        if (from.isEmpty() || to.isEmpty() || from == to) return
        if (from.contains("{{") || to.contains("{{") || from.contains('\n') || to.contains('\n')) return
        rawDependencies += ParamDependencyEdge(
            fromParam = from,
            toParam = to,
            kind = kind,
            viaVariable = viaVariable?.trim()?.takeIf { it.isNotEmpty() },
            viaConstruct = viaConstruct?.trim()?.takeIf { it.isNotEmpty() },
            confidence = confidence
        )
    }

    fun recordDataFlow(
        fromKind: TemplateFlowEndpointKind,
        fromName: String,
        toKind: TemplateFlowEndpointKind,
        toName: String,
        viaConstruct: String? = null,
        confidence: TemplateInferenceConfidence = TemplateInferenceConfidence.CONFIRMED
    ) {
        val f = fromName.trim()
        val t = toName.trim()
        if (f.isEmpty() || t.isEmpty() || (fromKind == toKind && f == t)) return
        rawDataFlowLinks += TemplateDataFlowLink(
            fromKind = fromKind,
            fromName = f,
            toKind = toKind,
            toName = t,
            viaConstruct = viaConstruct,
            confidence = confidence
        )
    }

    fun recordVarWriter(varName: String, paramName: String, construct: String, confidence: TemplateInferenceConfidence) {
        val v = varName.trim()
        val p = paramName.trim()
        if (v.isEmpty() || p.isEmpty()) return
        varWriters.getOrPut(v) { mutableListOf() }.add(p to confidence)
        recordDataFlow(
            fromKind = TemplateFlowEndpointKind.PARAM,
            fromName = p,
            toKind = TemplateFlowEndpointKind.VARIABLE,
            toName = v,
            viaConstruct = construct,
            confidence = confidence
        )
    }

    fun recordVarReader(varName: String, paramName: String, construct: String?, confidence: TemplateInferenceConfidence) {
        val v = varName.trim()
        val p = paramName.trim()
        if (v.isEmpty() || p.isEmpty()) return
        varReaders.getOrPut(v) { mutableListOf() }.add(VarReaderRecord(p, construct, confidence))
        touchParam(p, TemplateMetadataSource.WIKITEXT)?.relatedVariables?.add(v)
        recordDataFlow(
            fromKind = TemplateFlowEndpointKind.VARIABLE,
            fromName = v,
            toKind = TemplateFlowEndpointKind.PARAM,
            toName = p,
            viaConstruct = construct,
            confidence = confidence
        )
    }

    fun recordVar(name: String, isWrite: Boolean, source: TemplateMetadataSource) {
        val clean = name.trim()
        if (clean.isEmpty() || clean.contains("{{") || clean.contains('\n')) return
        val acc = varMap.getOrPut(clean) { VariableAccumulator() }
        if (isWrite) acc.writeCount++ else acc.readCount++
        acc.sources += source
    }

    fun recordSmw(propName: String, paramNames: Collection<String>, viaSet: Boolean) {
        val cleanProp = propName.trim().trimStart(':')
        if (cleanProp.isEmpty() || cleanProp.contains("{{") || cleanProp.contains('\n')) return
        val existing = smwPropMap[cleanProp]
        val setRef = existing?.first ?: linkedSetOf()
        setRef.addAll(paramNames)
        smwPropMap[cleanProp] = setRef to ((existing?.second == true) || viaSet)
        for (p in paramNames) {
            touchParam(p, TemplateMetadataSource.WIKITEXT)?.let { acc ->
                acc.smwProperties += cleanProp
                acc.typeHints += TemplateParamTypeHint.SMW_PROPERTY
            }
        }
    }

    fun resolveParamNamesInContext(rawParamName: String, ctx: WalkContext): List<Pair<String, ArrayMapBinding?>> {
        val trimmed = rawParamName.trim()
        if (trimmed.isEmpty()) return emptyList()
        for (binding in ctx.arrayBindings.asReversed()) {
            if (binding.placeholder.isNotEmpty() && trimmed.contains(binding.placeholder)) {
                if (binding.staticValues.isNotEmpty()) {
                    val values = binding.staticValues.take(WikitextTemplateConstants.MAX_DYNAMIC_EXPANSION_VALUES)
                    val expanded = values.map { v -> trimmed.replace(binding.placeholder, v) }
                    val familyKey = "$trimmed|${binding.placeholder}"
                    if (familyKey !in dynamicFamilies) {
                        dynamicFamilies[familyKey] = TemplateDynamicParamFamily(
                            pattern = trimmed,
                            placeholder = binding.placeholder,
                            domainValues = values,
                            expandedNames = expanded,
                            compactLabel = buildCompactFamilyLabel(trimmed, binding.placeholder, values),
                            source = TemplateMetadataSource.WIKITEXT
                        )
                    }
                    return expanded.map { it to binding }
                } else {
                    // Dynamic/unbounded loop (e.g. `#countmap:@|...|1|{{#arraysize:...}}` or `#arrayprint` on user input):
                    // Model as a dynamic parameter family instead of losing or treating `@` as a static key.
                    val familyKey = "$trimmed|${binding.placeholder}|dyn"
                    if (familyKey !in dynamicFamilies) {
                        val compact = if (!binding.rangeHint.isNullOrBlank()) {
                            "$trimmed (${binding.rangeHint})"
                        } else {
                            trimmed
                        }
                        dynamicFamilies[familyKey] = TemplateDynamicParamFamily(
                            pattern = trimmed,
                            placeholder = binding.placeholder,
                            domainValues = emptyList(),
                            expandedNames = emptyList(),
                            compactLabel = compact,
                            source = TemplateMetadataSource.WIKITEXT
                        )
                    }
                    return listOf(trimmed to binding)
                }
            }
        }
        return listOf(trimmed to null)
    }

    fun extractReferencedParams(nodes: List<WikitextAstNode>, ctx: WalkContext): List<String> {
        val out = linkedSetOf<String>()

        fun collect(list: List<WikitextAstNode>, depth: Int) {
            if (depth > WikitextTemplateConstants.MAX_AST_DEPTH) return
            for (node in list) {
                when (node) {
                    is WikitextAstNode.Text -> {
                        for (binding in ctx.arrayBindings.asReversed()) {
                            if (binding.sourceParam != null &&
                                binding.placeholder.isNotEmpty() &&
                                node.content.contains(binding.placeholder)
                            ) {
                                out += binding.sourceParam
                            }
                        }
                    }
                    is WikitextAstNode.TemplateParamRef -> {
                        if (WikitextAstParser.isPureLiteral(node.nameNodes, allowNowiki = false)) {
                            val rawName = WikitextAstParser.extractPlainText(node.nameNodes, includeNowiki = false).trim()
                            for ((resolved, _) in resolveParamNamesInContext(rawName, ctx)) {
                                if (!resolved.contains("{{") && !resolved.contains("}}")) {
                                    out += resolved
                                }
                            }
                        } else {
                            collect(node.nameNodes, depth + 1)
                        }
                        node.defaultNodes?.let { collect(it, depth + 1) }
                    }
                    is WikitextAstNode.TemplateCall -> {
                        collect(node.targetNodes, depth + 1)
                        node.arguments.entries.forEach { collect(it.rawNodes, depth + 1) }
                    }
                    is WikitextAstNode.ParserFunctionCall -> {
                        when (node.normalizedName) {
                            "#param" -> {
                                extractParamFnTargets(node, ctx, out) { sub, d -> collect(sub, d) }
                            }
                            "#rawparam" -> {
                                val firstArg = node.firstArgNodes
                                if (WikitextAstParser.isPureLiteral(firstArg, allowNowiki = false)) {
                                    val rawName = WikitextAstParser.extractPlainText(firstArg, includeNowiki = false).trim()
                                    if (rawName.isNotEmpty()) {
                                        resolveParamNamesInContext(rawName, ctx).forEach { (resolved, _) ->
                                            if (!resolved.contains("{{") && !resolved.contains("}}")) out += resolved
                                        }
                                    }
                                } else {
                                    collect(firstArg, depth + 1)
                                }
                                node.extraArguments.entries.forEach { collect(it.rawNodes, depth + 1) }
                            }
                            "#arrayindex" -> {
                                // Resolve directly to the indexed array's source parameter (`arrayKeyToParam[arrKey]`)
                                // and do NOT attribute subscript expressions (e.g. `{{#arraysearch:位置数组|@@}}`) as value sources.
                                val arrKeyNodes = node.firstArgNodes
                                if (WikitextAstParser.isPureLiteral(arrKeyNodes, allowNowiki = false)) {
                                    val arrKey = WikitextAstParser.extractPlainText(arrKeyNodes, includeNowiki = false).trim()
                                    arrayKeyToParam[arrKey]?.let { out += it }
                                }
                                // Optional 3rd arg is fallback default value
                                node.extraArguments.entries.getOrNull(1)?.let { fallbackEntry ->
                                    collect(fallbackEntry.rawNodes, depth + 1)
                                }
                            }
                            "#arraysize" -> {
                                val arrKeyNodes = node.firstArgNodes
                                if (WikitextAstParser.isPureLiteral(arrKeyNodes, allowNowiki = false)) {
                                    val arrKey = WikitextAstParser.extractPlainText(arrKeyNodes, includeNowiki = false).trim()
                                    arrayKeyToParam[arrKey]?.let { out += it }
                                }
                            }
                            else -> {
                                node.allArgs.forEach { collect(it, depth + 1) }
                            }
                        }
                    }
                    is WikitextAstNode.WikiLink -> {
                        collect(node.targetNodes, depth + 1)
                        node.segments.forEach { collect(it.rawNodes, depth + 1) }
                    }
                    is WikitextAstNode.ExternalLink -> {
                        collect(node.urlNodes, depth + 1)
                        collect(node.labelNodes, depth + 1)
                    }
                    is WikitextAstNode.HtmlTag -> {
                        if (node.attributeNodes.isNotEmpty()) collect(node.attributeNodes, depth + 1)
                    }
                    is WikitextAstNode.Comment,
                    is WikitextAstNode.Nowiki,
                    is WikitextAstNode.ArgumentList -> Unit
                }
            }
        }

        collect(nodes, 0)
        return out.toList()
    }

    private inline fun extractParamFnTargets(
        call: WikitextAstNode.ParserFunctionCall,
        ctx: WalkContext,
        out: MutableSet<String>,
        fallbackCollect: (List<WikitextAstNode>, Int) -> Unit
    ) {
        val entries = listOf(
            WikitextAstParser.splitArgumentEntry(
                call.firstArgNodes,
                call.firstArgNodes.firstOrNull()?.startOffset ?: call.startOffset,
                call.firstArgNodes.lastOrNull()?.endOffset ?: call.endOffset
            )
        ) + call.extraArguments.entries
        for (idx in entries.indices) {
            val entry = entries[idx]
            val candidateNodes = if (entry.isNamed) entry.nameNodes.orEmpty() else entry.rawNodes
            if (WikitextAstParser.isPureLiteral(candidateNodes, allowNowiki = false)) {
                val raw = WikitextAstParser.extractPlainText(candidateNodes, includeNowiki = false).trim()
                if (raw.isEmpty()) continue
                if (idx == 0 && raw in WikitextTemplateConstants.PARAM_MODE_TOKENS) continue
                if (entry.isNamed && raw.lowercase() in WikitextTemplateConstants.PARAM_META_KEYS) continue
                resolveParamNamesInContext(raw, ctx).forEach { (resolved, _) ->
                    if (!resolved.contains("{{") && !resolved.contains("}}")) out += resolved
                }
            } else {
                fallbackCollect(candidateNodes, 1)
            }
        }
    }

    private fun buildCompactFamilyLabel(pattern: String, placeholder: String, values: List<String>): String {
        val ints = values.mapNotNull { it.toIntOrNull() }
        if (ints.size == values.size && ints.size >= 2) {
            val sorted = ints.sorted()
            val isContiguous = sorted.zipWithNext().all { (a, b) -> b == a + 1 }
            if (isContiguous) {
                return pattern.replace(placeholder, "${sorted.first()}..${sorted.last()}")
            }
        }
        return if (values.size <= 4) {
            pattern.replace(placeholder, "{${values.joinToString(",")}}")
        } else {
            pattern.replace(placeholder, "{${values.take(3).joinToString(",")}…}")
        }
    }
}
