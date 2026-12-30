package cc.thbwiki.reader.data.template

import cc.thbwiki.reader.data.editor.TemplateDataSchema
import cc.thbwiki.reader.data.lua.analysis.LuaModuleAnalysisReport
import cc.thbwiki.reader.data.lua.analysis.LuaModuleAnalyzer

/**
 * Pure Kotlin deep static analyzer for MediaWiki / THBWiki templates backed by [WikitextAstParser].
 *
 * Orchestrates:
 * 1. Transclusion section splitting & `/doc` skeleton extraction ([WikitextTemplateDocExtractor]).
 * 2. Recursive-descent AST traversal & THBWiki parser-function analysis ([WikitextParserFunctionWalker]).
 * 3. Scribunto Lua static analysis ([LuaTemplateAnalyzer]).
 * 4. TemplateData fusion, dynamic family grouping, variable-flow resolution, and report assembly
 *    ([WikitextTemplateReportFinalizer]).
 */
object WikitextTemplateAnalyzer {

    private val REDIRECT_REGEX = Regex("""^\s*#(?:REDIRECT|重定向)\s*\[\[([^\]|#]+)(?:[|#][^\]]*)?]]""", RegexOption.IGNORE_CASE)

    /**
     * Extracts unique bare Lua module names invoked via `{{#invoke:模块名|...}}` from template
     * wikitext using the recursive-descent AST (ignoring comments, `<noinclude>`, and `<nowiki>`).
     */
    fun extractInvokedModules(rawWikitext: String): List<String> {
        if (rawWikitext.isBlank()) return emptyList()
        val sections = WikitextTemplateDocExtractor.splitTemplateSections(rawWikitext)
        val ast = WikitextAstParser.parse(sections.rawBody)
        val modules = linkedSetOf<String>()
        fun visit(nodes: List<WikitextAstNode>, depth: Int) {
            if (depth > WikitextTemplateConstants.MAX_AST_DEPTH) return
            for (node in nodes) {
                when (node) {
                    is WikitextAstNode.ParserFunctionCall -> {
                        if (node.normalizedName == "#invoke" &&
                            WikitextAstParser.isPureLiteral(node.firstArgNodes, allowNowiki = false)
                        ) {
                            val mod = normalizeModuleName(
                                WikitextAstParser.extractPlainText(node.firstArgNodes, includeNowiki = false)
                            )
                            if (mod.isNotEmpty() && !mod.contains('\n')) {
                                modules += mod
                            }
                        }
                        node.allArgs.forEach { visit(it, depth + 1) }
                    }
                    is WikitextAstNode.TemplateCall -> {
                        visit(node.targetNodes, depth + 1)
                        node.arguments.entries.forEach { visit(it.rawNodes, depth + 1) }
                    }
                    is WikitextAstNode.TemplateParamRef -> {
                        visit(node.nameNodes, depth + 1)
                        node.defaultNodes?.let { visit(it, depth + 1) }
                    }
                    is WikitextAstNode.WikiLink -> {
                        visit(node.targetNodes, depth + 1)
                        node.segments.forEach { visit(it.rawNodes, depth + 1) }
                    }
                    is WikitextAstNode.ExternalLink -> {
                        visit(node.urlNodes, depth + 1)
                        visit(node.labelNodes, depth + 1)
                    }
                    is WikitextAstNode.HtmlTag -> {
                        if (node.attributeNodes.isNotEmpty()) visit(node.attributeNodes, depth + 1)
                    }
                    else -> Unit
                }
            }
        }
        visit(ast, 0)
        return modules.toList()
    }

    data class TemplateInspectionTarget(
        val fetchTitle: String,
        val templateDataTitle: String,
        val docTitle: String,
        val displayName: String,
        val callInvocationName: String,
        val isNonTemplatePage: Boolean
    )

    private val NON_TEMPLATE_NAMESPACE_PREFIXES = listOf(
        "用户:", "User:", "用户讨论:", "User talk:",
        "讨论:", "Talk:",
        "帮助:", "Help:", "帮助讨论:", "Help talk:",
        "分类:", "Category:", "分类讨论:", "Category talk:",
        "THBWiki:", "Project:", "THBWiki讨论:", "Project talk:",
        "模块:", "Module:", "模块讨论:", "Module talk:",
        "文件:", "File:", "Image:", "图像:",
        "MediaWiki:", "MediaWiki讨论:", "MediaWiki talk:",
        "属性:", "Property:", "表单:", "Form:",
        "草稿:", "Draft:", "沙盒:", "Sandbox:"
    )

    fun hasExplicitNonTemplateNamespace(raw: String): Boolean {
        val trimmed = raw.trim().replace('_', ' ')
        return NON_TEMPLATE_NAMESPACE_PREFIXES.any { prefix ->
            trimmed.startsWith(prefix, ignoreCase = true) && trimmed.length > prefix.length
        }
    }

    /**
     * Resolves an inspection input into exact MediaWiki fetch/display/invocation titles:
     * - `"人物信息"` / `"模板:人物信息"` / `"Template:Foo"` -> Template namespace (`isNonTemplatePage = false`).
     * - `"用户:Ariesagittarius/沙盒"` (explicit non-Template namespace) -> raw page (`isNonTemplatePage = true`).
     * - `":博丽灵梦"` (MediaWiki mainspace transclusion prefix `:`) -> mainspace page (`isNonTemplatePage = true`).
     */
    fun resolveInspectionTarget(rawInput: String): TemplateInspectionTarget {
        val trimmed = rawInput.trim().replace('_', ' ')
        if (trimmed.isEmpty()) {
            return TemplateInspectionTarget("", "", "", "", "", isNonTemplatePage = false)
        }
        if (trimmed.startsWith("Template:", ignoreCase = true) || trimmed.startsWith("模板:")) {
            val bare = normalizeTemplateName(trimmed)
            return TemplateInspectionTarget(
                fetchTitle = "模板:$bare",
                templateDataTitle = "Template:$bare",
                docTitle = "模板:$bare/doc",
                displayName = bare,
                callInvocationName = bare,
                isNonTemplatePage = false
            )
        }
        if (trimmed.startsWith(":")) {
            val mainPage = trimmed.substring(1).trim()
            if (mainPage.isEmpty()) {
                return TemplateInspectionTarget("", "", "", "", "", isNonTemplatePage = true)
            }
            return TemplateInspectionTarget(
                fetchTitle = mainPage,
                templateDataTitle = mainPage,
                docTitle = "$mainPage/doc",
                displayName = mainPage,
                callInvocationName = ":$mainPage",
                isNonTemplatePage = true
            )
        }
        if (hasExplicitNonTemplateNamespace(trimmed)) {
            return TemplateInspectionTarget(
                fetchTitle = trimmed,
                templateDataTitle = trimmed,
                docTitle = "$trimmed/doc",
                displayName = trimmed,
                callInvocationName = trimmed,
                isNonTemplatePage = true
            )
        }
        return TemplateInspectionTarget(
            fetchTitle = "模板:$trimmed",
            templateDataTitle = "Template:$trimmed",
            docTitle = "模板:$trimmed/doc",
            displayName = trimmed,
            callInvocationName = trimmed,
            isNonTemplatePage = false
        )
    }

    /**
     * Encodes any Wiki page title (mainspace, User sandbox, Template, etc.) into the exact
     * target string accepted by [resolveInspectionTarget] and `TemplateInspectorScreen`.
     */
    fun encodeRawPageAsTemplateTarget(pageTitle: String): String {
        val trimmed = pageTitle.trim().replace('_', ' ')
        if (trimmed.isEmpty()) return ""
        return when {
            trimmed.startsWith("Template:", ignoreCase = true) || trimmed.startsWith("模板:") ->
                normalizeTemplateName(trimmed)
            trimmed.startsWith(":") -> trimmed
            hasExplicitNonTemplateNamespace(trimmed) -> trimmed
            else -> ":$trimmed"
        }
    }

    fun normalizeTemplateName(raw: String): String {
        val trimmed = raw.trim().replace('_', ' ')
        return when {
            trimmed.startsWith("Template:", ignoreCase = true) -> trimmed.substring("Template:".length).trim()
            trimmed.startsWith("模板:") -> trimmed.substring("模板:".length).trim()
            else -> trimmed
        }
    }

    fun normalizeModuleName(raw: String): String {
        val trimmed = raw.trim().replace('_', ' ')
        return when {
            trimmed.startsWith("Module:", ignoreCase = true) -> trimmed.substring("Module:".length).trim()
            trimmed.startsWith("模块:") -> trimmed.substring("模块:".length).trim()
            else -> trimmed
        }
    }

    internal fun maskHtmlComments(text: String): String =
        WikitextTemplateDocExtractor.maskHtmlComments(text)

    fun analyze(
        templateTitle: String,
        rawWikitext: String,
        docWikitext: String? = null,
        templateData: TemplateDataSchema? = null,
        luaSources: Map<String, String> = emptyMap(),
        extraParserFunctions: Set<String> = emptySet()
    ): TemplateInspectionReport {
        val target = resolveInspectionTarget(templateTitle)
        val bareName = target.callInvocationName.ifBlank { normalizeTemplateName(templateTitle).ifBlank { templateTitle.trim() } }
        val fullTitle = target.fetchTitle.ifBlank { if (bareName.isNotEmpty()) "模板:$bareName" else templateTitle.trim() }

        val redirectMatch = REDIRECT_REGEX.find(rawWikitext)
        val redirectTarget = redirectMatch?.groupValues?.getOrNull(1)?.trim()?.takeIf { it.isNotEmpty() }

        // 1. Split <includeonly> / <onlyinclude> body vs <noinclude> documentation
        val sections = WikitextTemplateDocExtractor.splitTemplateSections(rawWikitext)
        val effectiveDoc = when {
            !docWikitext.isNullOrBlank() -> docWikitext
            sections.noincludeDoc.isNotBlank() -> sections.noincludeDoc
            else -> ""
        }
        val docSourceTitle = when {
            !docWikitext.isNullOrBlank() -> "$fullTitle/doc"
            sections.noincludeDoc.isNotBlank() -> "$fullTitle (noinclude)"
            else -> null
        }

        val docSkeleton = WikitextTemplateDocExtractor.extractDocSkeleton(effectiveDoc, bareName)

        val normalizedLuaMap = linkedMapOf<String, String>()
        luaSources.forEach { (k, v) ->
            val modName = normalizeModuleName(k)
            if (modName.isNotEmpty()) {
                normalizedLuaMap[modName] = v
            }
        }

        // 2. Recursive AST traversal
        val session = TemplateAnalysisSession(normalizedLuaMap = normalizedLuaMap)
        val normalizedExtraFns = extraParserFunctions
            .mapNotNull { it.trim().removePrefix("#").lowercase().takeIf(String::isNotEmpty) }
            .toSet()
        val bodyAst = WikitextAstParser.parse(
            source = sections.rawBody,
            extraColonParserFunctions = normalizedExtraFns
        )
        WikitextParserFunctionWalker.walkNodes(bodyAst, WalkContext(), session)

        // 3. Analyze referenced Lua modules (regex heuristics + full Lua 5.1 AST 3-layer analyzer)
        val modulesToAnalyze = linkedSetOf<String>()
        session.luaInvocations.forEach { modulesToAnalyze += it.moduleName }
        normalizedLuaMap.keys.forEach { modulesToAnalyze += it }

        val allLuaStaticTables = mutableListOf<LuaStaticTableHint>()
        val luaModuleReports = linkedMapOf<String, LuaModuleAnalysisReport>()
        for (modName in modulesToAnalyze) {
            val luaCode = normalizedLuaMap[modName] ?: continue
            val luaRes = LuaTemplateAnalyzer.analyze(modName, luaCode)
            allLuaStaticTables += luaRes.staticTables

            val astReport = runCatching {
                LuaModuleAnalyzer.analyze("模块:$modName", luaCode)
            }.getOrNull()
            if (astReport != null) {
                luaModuleReports[modName] = astReport
            }

            luaRes.variables.forEach { (varName, count) ->
                val acc = session.varMap.getOrPut(varName) { VariableAccumulator() }
                acc.readCount += count.reads
                acc.writeCount += count.writes
                acc.sources += TemplateMetadataSource.LUA
            }

            luaRes.params.forEach { (pName, finding) ->
                val acc = session.paramMap.getOrPut(pName) {
                    ParamAccumulator(
                        name = pName,
                        isPositional = finding.isPositional
                    )
                }
                acc.sources += TemplateMetadataSource.LUA
                acc.aliases.addAll(finding.aliases)
                if (finding.isDynamicKey) {
                    acc.isDynamicKey = true
                    acc.isDynamicExpanded = true
                    if (acc.dynamicPattern == null) acc.dynamicPattern = finding.dynamicPattern
                }
                if (finding.defaultValue != null && acc.defaultValue == null) {
                    acc.defaultValue = finding.defaultValue
                    acc.defaultValueConfidence = TemplateInferenceConfidence.INFERRED
                }
                acc.enumValues.addAll(finding.enumValues)
                acc.relatedVariables.addAll(finding.relatedVariables)
            }

            // Enrich with deterministic Lua 5.1 AST parameter findings & cross-boundary data flow
            astReport?.deterministicParams?.forEach { astParam ->
                val acc = session.paramMap.getOrPut(astParam.name) {
                    ParamAccumulator(
                        name = astParam.name,
                        isPositional = astParam.isPositional
                    )
                }
                acc.sources += TemplateMetadataSource.LUA
                acc.aliases.addAll(astParam.aliases)
                if (astParam.defaultValue != null && acc.defaultValue == null) {
                    acc.defaultValue = astParam.defaultValue
                    acc.defaultValueConfidence = TemplateInferenceConfidence.INFERRED
                }
                acc.enumValues.addAll(astParam.enumValues)
                if (astParam.isConditionalGuard) {
                    acc.testedInCondition = true
                }
            }
        }

        // 4. Merge /doc or <noinclude> skeleton metadata
        docSkeleton.paramOrder.forEach { docParam ->
            val acc = session.paramMap.getOrPut(docParam) { ParamAccumulator(name = docParam) }
            acc.sources += TemplateMetadataSource.DOC
            docSkeleton.descriptions[docParam]?.takeIf { it.isNotBlank() }?.let { hint ->
                if (acc.description.isBlank()) acc.description = hint
            }
            if (docParam in docSkeleton.requiredParams) {
                acc.docRequired = true
            }
            if (docParam in docSkeleton.deprecatedParams) {
                acc.isDeprecated = true
            }
        }

        // 5. Merge TemplateData (highest priority metadata)
        val tdOrder = templateData?.paramOrder.orEmpty()
        val tdAliasToPrimary = HashMap<String, String>()
        templateData?.params?.forEach { tdParam ->
            tdParam.aliases.forEach { alias ->
                tdAliasToPrimary[alias.trim()] = tdParam.name.trim()
            }
        }

        templateData?.params?.forEach { tdParam ->
            val primaryName = tdParam.name.trim()
            if (primaryName.isEmpty()) return@forEach
            val acc = session.paramMap.getOrPut(primaryName) { ParamAccumulator(name = primaryName) }
            for (alias in tdParam.aliases) {
                val cleanAlias = alias.trim()
                if (cleanAlias.isNotEmpty() && cleanAlias != primaryName) {
                    acc.aliases += cleanAlias
                    session.paramMap.remove(cleanAlias)?.let { aliasAcc ->
                        WikitextTemplateReportFinalizer.mergeAccumulatorInto(source = aliasAcc, target = acc)
                    }
                }
            }
            WikitextTemplateReportFinalizer.applyTemplateDataMetadata(tdParam, acc)
        }

        // 6. Detect sequential numbered parameter groups (e.g. 内容1..内容10, 官网2..官网6)
        val indexedGroups = WikitextTemplateReportFinalizer.buildIndexedParamGroups(session.paramMap)
        val paramToGroupKey = HashMap<String, String>()
        indexedGroups.forEach { grp ->
            grp.memberNames.forEach { member ->
                paramToGroupKey[member] = grp.groupKey
            }
        }

        // 7. Deterministic author-friendly ordering
        val orderScore = HashMap<String, Int>()
        var cursor = 0
        for (name in tdOrder) {
            if (name !in orderScore) orderScore[name] = cursor++
        }
        templateData?.params?.forEach { p ->
            if (p.name !in orderScore) orderScore[p.name] = cursor++
        }
        for (name in docSkeleton.paramOrder) {
            val mapped = tdAliasToPrimary[name] ?: name
            if (mapped !in orderScore) orderScore[mapped] = cursor++
        }
        for (name in session.paramMap.keys) {
            if (name !in orderScore) orderScore[name] = cursor++
        }

        val finalParams = session.paramMap.values
            .map { acc -> WikitextTemplateReportFinalizer.finalizeParam(acc, paramToGroupKey[acc.name]) }
            .sortedWith(
                compareBy<InspectedTemplateParam> { it.isDeprecated }
                    .thenBy { orderScore[it.name] ?: Int.MAX_VALUE }
            )

        val finalVariables = session.varMap.entries
            .map { (name, acc) ->
                TemplateVariableUsage(
                    name = name,
                    readCount = acc.readCount,
                    writeCount = acc.writeCount,
                    sources = acc.sources.toSet()
                )
            }
            .sortedWith(compareByDescending<TemplateVariableUsage> { it.writeCount + it.readCount }.thenBy { it.name })

        val finalSubtemplates = session.subtemplateCounts.entries
            .map { (name, count) ->
                TemplateSubtemplateCall(
                    name = name,
                    fullTitle = "模板:$name",
                    callCount = count
                )
            }
            .sortedWith(compareByDescending<TemplateSubtemplateCall> { it.callCount }.thenBy { it.name })

        val finalParserFunctions = session.parserFunctionMap.values
            .map { acc ->
                TemplateParserFunctionUsage(
                    name = acc.name,
                    hasHash = acc.hasHash,
                    category = acc.category,
                    callCount = acc.callCount,
                    sampleFirstArg = acc.sampleFirstArg,
                    isKnown = acc.isKnown
                )
            }
            .sortedWith(
                compareBy<TemplateParserFunctionUsage> { it.category.ordinal }
                    .thenByDescending { it.callCount }
                    .thenBy { it.name }
            )

        val finalSmwProps = session.smwPropMap.entries
            .map { (prop, pair) ->
                TemplateSmwPropertyUsage(
                    propertyName = prop,
                    sourceParams = pair.first.toList(),
                    viaSet = pair.second
                )
            }
            .sortedBy { it.propertyName }

        val callSkeleton = WikitextTemplateReportFinalizer.generateCallSkeleton(
            templateName = bareName,
            params = finalParams,
            indexedGroups = indexedGroups
        )

        val description = templateData?.description?.trim().orEmpty()
            .ifBlank { WikitextTemplateDocExtractor.extractLeadDocSummary(effectiveDoc) }

        // 8. Resolve VAR_FLOW dependencies (`#vardefine` writer -> `#var` reader) & deduplicate edges
        val resolvedVarWriters = WikitextTemplateReportFinalizer.resolveTransitiveVarWriters(
            session.varWriters,
            session.varToVar
        )
        for ((varName, readers) in session.varReaders) {
            val writers = resolvedVarWriters[varName].orEmpty()
            for ((writerParam, writeConf) in writers) {
                for (reader in readers) {
                    if (writerParam != reader.paramName) {
                        session.recordDependency(
                            fromParam = writerParam,
                            toParam = reader.paramName,
                            kind = ParamDependencyKind.VAR_FLOW,
                            viaVariable = varName,
                            viaConstruct = reader.construct ?: "#var:$varName",
                            confidence = WikitextTemplateReportFinalizer.minConfidence(writeConf, reader.confidence)
                        )
                    }
                }
            }
        }

        val validParamNames = finalParams.mapTo(HashSet()) { it.name }
        val finalDependencies = WikitextTemplateReportFinalizer.deduplicateAndSortDependencies(
            raw = session.rawDependencies,
            aliasToPrimary = tdAliasToPrimary,
            validParamNames = validParamNames,
            orderScore = orderScore
        )

        val finalDataFlowLinks = WikitextTemplateReportFinalizer.deduplicateDataFlowLinks(
            raw = session.rawDataFlowLinks,
            aliasToPrimary = tdAliasToPrimary,
            validParamNames = validParamNames
        )

        return TemplateInspectionReport(
            templateName = bareName,
            fullTitle = fullTitle,
            description = description,
            params = finalParams,
            indexedGroups = indexedGroups,
            dynamicFamilies = session.dynamicFamilies.values.toList(),
            subtemplates = finalSubtemplates,
            parserFunctions = finalParserFunctions,
            luaInvocations = session.luaInvocations,
            luaModuleReports = luaModuleReports,
            variables = finalVariables,
            arrayLoops = session.arrayLoops,
            smwProperties = finalSmwProps,
            luaStaticTables = allLuaStaticTables,
            callSkeleton = callSkeleton,
            docSourceTitle = docSourceTitle,
            docWikitextUsed = effectiveDoc,
            rawBodyWikitext = sections.rawBody,
            rawWikitext = rawWikitext,
            luaSources = normalizedLuaMap.mapKeys { (mod, _) -> "模块:$mod" },
            hasTemplateData = templateData != null,
            hasLua = session.luaInvocations.isNotEmpty() || normalizedLuaMap.isNotEmpty(),
            isRedirect = redirectTarget != null,
            redirectTarget = redirectTarget,
            unknownParserFunctions = session.unknownParserFunctions.toList(),
            dependencies = finalDependencies,
            dataFlowLinks = finalDataFlowLinks
        )
    }
}
