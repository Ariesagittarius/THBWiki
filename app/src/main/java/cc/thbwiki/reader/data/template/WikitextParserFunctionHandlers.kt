package cc.thbwiki.reader.data.template

/**
 * AST traversal and parser-function semantics for [WikitextTemplateAnalyzer].
 * Handles MediaWiki core parser functions, Arrays extension, Variables extension,
 * SMW (`#set`/`#subobject`), and THBWiki TemplateFunctions (`#param`, `#rawparam`,
 * `#countmap`, `#multitem`, `#multimap`, etc.).
 */
internal object WikitextParserFunctionWalker {

    fun walkNodes(
        nodes: List<WikitextAstNode>,
        ctx: WalkContext,
        session: TemplateAnalysisSession
    ) {
        if (nodes.isEmpty() || ctx.depth > WikitextTemplateConstants.MAX_AST_DEPTH) return

        for (idx in nodes.indices) {
            when (val node = nodes[idx]) {
                is WikitextAstNode.Comment,
                is WikitextAstNode.Nowiki -> Unit

                is WikitextAstNode.Text -> {
                    // Detect bare URL prefix immediately preceding a TemplateParamRef: `https://{{{url|}}}`
                    val nextNode = nodes.getOrNull(idx + 1)
                    if (nextNode is WikitextAstNode.TemplateParamRef &&
                        (node.content.endsWith("https://", ignoreCase = true) ||
                            node.content.endsWith("http://", ignoreCase = true))
                    ) {
                        session.extractReferencedParams(listOf(nextNode), ctx).forEach { p ->
                            session.touchParam(p, TemplateMetadataSource.WIKITEXT)?.typeHints?.add(TemplateParamTypeHint.URL)
                        }
                    }
                }

                is WikitextAstNode.HtmlTag -> {
                    if (!node.tagName.equals("templatestyles", ignoreCase = true) &&
                        node.attributeNodes.isNotEmpty()
                    ) {
                        walkNodes(node.attributeNodes, ctx.copy(depth = ctx.depth + 1), session)
                    }
                }

                is WikitextAstNode.WikiLink -> {
                    inspectWikiLinkSemantics(node, ctx, session)
                    val nextCtx = ctx.copy(depth = ctx.depth + 1)
                    walkNodes(node.targetNodes, nextCtx, session)
                    node.segments.forEach { walkNodes(it.rawNodes, nextCtx, session) }
                }

                is WikitextAstNode.ExternalLink -> {
                    if (containsParamRef(node.urlNodes)) {
                        session.extractReferencedParams(node.urlNodes, ctx).forEach { p ->
                            session.touchParam(p, TemplateMetadataSource.WIKITEXT)?.typeHints?.add(TemplateParamTypeHint.URL)
                        }
                    }
                    val nextCtx = ctx.copy(depth = ctx.depth + 1)
                    walkNodes(node.urlNodes, nextCtx, session)
                    walkNodes(node.labelNodes, nextCtx, session)
                }

                is WikitextAstNode.TemplateParamRef -> {
                    walkTemplateParamRef(node, ctx, session)
                }

                is WikitextAstNode.TemplateCall -> {
                    walkTemplateCall(node, ctx, session)
                }

                is WikitextAstNode.ParserFunctionCall -> {
                    handleParserFunctionAst(node, ctx, session)
                }

                is WikitextAstNode.ArgumentList -> Unit
            }
        }
    }

    private fun walkTemplateParamRef(
        node: WikitextAstNode.TemplateParamRef,
        ctx: WalkContext,
        session: TemplateAnalysisSession
    ) {
        val isStaticName = WikitextAstParser.isPureLiteral(node.nameNodes, allowNowiki = false)
        if (isStaticName) {
            val rawName = WikitextAstParser.extractPlainText(node.nameNodes, includeNowiki = false).trim()
            val resolvedList = session.resolveParamNamesInContext(rawName, ctx)
            val fallbackVarNames = node.defaultNodes?.let(::extractDirectVarReadsFromAst).orEmpty()
            val (literalDefault, defaultConf) = extractLiteralDefault(node.defaultNodes)
            val directFallbackInfo = node.defaultNodes?.let { defNodes ->
                extractDirectFallbackParams(defNodes, ctx, session)
            }
            val derivedSources = node.defaultNodes?.let { defNodes ->
                extractDerivedDefaultParams(defNodes, ctx, session)
            }.orEmpty()

            for ((resolvedName, binding) in resolvedList) {
                val acc = session.touchParam(resolvedName, TemplateMetadataSource.WIKITEXT) ?: continue
                if (binding != null) {
                    acc.isDynamicExpanded = true
                    val patternDisplay = if (binding.staticValues.isEmpty() && !binding.rangeHint.isNullOrBlank()) {
                        "$rawName (${binding.rangeHint})"
                    } else {
                        rawName
                    }
                    if (acc.dynamicPattern == null) {
                        acc.dynamicPattern = patternDisplay
                    }
                    if (binding.staticValues.isNotEmpty()) {
                        if (acc.dynamicDomain.isEmpty()) {
                            acc.dynamicDomain.addAll(
                                binding.staticValues.take(WikitextTemplateConstants.MAX_DYNAMIC_EXPANSION_VALUES)
                            )
                        }
                    } else {
                        acc.isDynamicKey = true
                    }
                }
                if (ctx.insideOpaqueParserFunction) {
                    acc.seenInOpaqueParserFunction = true
                } else {
                    acc.seenOutsideOpaqueParserFunction = true
                }
                if (node.hasPipe) {
                    acc.hasPipeDefault = true
                    if (literalDefault != null &&
                        (acc.defaultValue == null ||
                            defaultConf == TemplateInferenceConfidence.CONFIRMED &&
                            acc.defaultValueConfidence != TemplateInferenceConfidence.CONFIRMED)
                    ) {
                        acc.defaultValue = literalDefault
                        acc.defaultValueConfidence = defaultConf
                    }
                } else if (!ctx.insideConditionalBranch &&
                    !ctx.insideOpaqueParserFunction &&
                    resolvedName !in ctx.guardedParams
                ) {
                    acc.unconditionalNoDefault = true
                }
                if (ctx.insideConditionalBranch) {
                    acc.seenInConditionalBranch = true
                } else if (!ctx.insideOpaqueParserFunction) {
                    acc.seenUnconditionally = true
                }

                // 1. GUARDS edges from nearest enclosing conditional
                val guardConf = if (!ctx.insideOpaqueParserFunction && binding == null) {
                    TemplateInferenceConfidence.CONFIRMED
                } else {
                    TemplateInferenceConfidence.INFERRED
                }
                for (guardParam in ctx.immediateGuardParams) {
                    if (guardParam != resolvedName) {
                        session.recordDependency(
                            fromParam = guardParam,
                            toParam = resolvedName,
                            kind = ParamDependencyKind.GUARDS,
                            viaConstruct = ctx.immediateGuardConstruct,
                            confidence = guardConf
                        )
                    }
                }

                // 2. VAR_FLOW reader from conditional guard on `#var:V`
                for (guardVar in ctx.immediateGuardVars) {
                    session.recordVarReader(
                        varName = guardVar,
                        paramName = resolvedName,
                        construct = ctx.immediateGuardConstruct ?: "#var",
                        confidence = guardConf
                    )
                }

                // 3. VAR_FLOW reader from default fallback `{{{B|{{#var:V}}}}}`
                if (fallbackVarNames.isNotEmpty()) {
                    acc.relatedVariables.addAll(fallbackVarNames)
                    val varFallbackConf = if (!ctx.insideOpaqueParserFunction) {
                        TemplateInferenceConfidence.CONFIRMED
                    } else {
                        TemplateInferenceConfidence.INFERRED
                    }
                    for (vName in fallbackVarNames) {
                        session.recordVarReader(
                            varName = vName,
                            paramName = resolvedName,
                            construct = "#var",
                            confidence = varFallbackConf
                        )
                    }
                }

                // 4. FALLBACK edges from nested param default `{{{新参数|{{{旧参数|}}}}}}`
                if (directFallbackInfo != null) {
                    val (fallbackNames, fbConf) = directFallbackInfo
                    val effectiveFbConf = if (ctx.insideOpaqueParserFunction || binding != null) {
                        minConfidence(fbConf, TemplateInferenceConfidence.INFERRED)
                    } else {
                        fbConf
                    }
                    for (fbParam in fallbackNames) {
                        if (fbParam != resolvedName) {
                            session.recordDependency(
                                fromParam = resolvedName,
                                toParam = fbParam,
                                kind = ParamDependencyKind.FALLBACK,
                                viaConstruct = "{{{|}}}",
                                confidence = effectiveFbConf
                            )
                        }
                    }
                }

                // 5. DERIVES edges from known computed defaults `{{{目标|{{#expr:{{{源|0}}}+1}}}}}`
                for ((srcParam, construct, dConf) in derivedSources) {
                    if (srcParam != resolvedName) {
                        val effectiveDConf = if (ctx.insideOpaqueParserFunction || binding != null) {
                            minConfidence(dConf, TemplateInferenceConfidence.INFERRED)
                        } else {
                            dConf
                        }
                        session.recordDependency(
                            fromParam = srcParam,
                            toParam = resolvedName,
                            kind = ParamDependencyKind.DERIVES,
                            viaConstruct = construct,
                            confidence = effectiveDConf
                        )
                    }
                }
            }
        } else {
            // Dynamic param name like `{{{ {{{key}}} }}}`: walk nested nodes without inventing bogus param
            walkNodes(node.nameNodes, ctx.copy(depth = ctx.depth + 1), session)
        }

        // Always walk default expression independently while preserving `guardedParams`
        node.defaultNodes?.let { defNodes ->
            walkNodes(
                defNodes,
                ctx.copy(
                    immediateGuardParams = emptySet(),
                    immediateGuardConstruct = null,
                    immediateGuardVars = emptySet(),
                    depth = ctx.depth + 1
                ),
                session
            )
        }
    }

    private fun walkTemplateCall(
        node: WikitextAstNode.TemplateCall,
        ctx: WalkContext,
        session: TemplateAnalysisSession
    ) {
        var resolvedSubtemplate: String? = null
        if (WikitextAstParser.isPureLiteral(node.targetNodes, allowNowiki = false)) {
            val rawCallName = WikitextAstParser.extractPlainText(node.targetNodes, includeNowiki = false).trim()
            val cleanTpl = WikitextTemplateAnalyzer.normalizeTemplateName(rawCallName)
            if (cleanTpl.isNotEmpty() &&
                cleanTpl.uppercase() !in WikitextTemplateConstants.MAGIC_WORD_NAMES &&
                !cleanTpl.startsWith("/")
            ) {
                session.subtemplateCounts[cleanTpl] = (session.subtemplateCounts[cleanTpl] ?: 0) + 1
                resolvedSubtemplate = cleanTpl
            }
        }
        if (resolvedSubtemplate != null && !ctx.insideOpaqueParserFunction) {
            for (entry in node.arguments.entries) {
                val argNodes = entry.valueNodes
                val varsInArg = extractDirectVarReadsFromAst(argNodes)
                for (v in varsInArg) {
                    session.recordDataFlow(
                        fromKind = TemplateFlowEndpointKind.VARIABLE,
                        fromName = v,
                        toKind = TemplateFlowEndpointKind.SUBTEMPLATE,
                        toName = resolvedSubtemplate,
                        viaConstruct = "{{$resolvedSubtemplate}}",
                        confidence = TemplateInferenceConfidence.CONFIRMED
                    )
                }
                val paramsInArg = session.extractReferencedParams(argNodes, ctx)
                for (p in paramsInArg) {
                    session.recordDataFlow(
                        fromKind = TemplateFlowEndpointKind.PARAM,
                        fromName = p,
                        toKind = TemplateFlowEndpointKind.SUBTEMPLATE,
                        toName = resolvedSubtemplate,
                        viaConstruct = "{{$resolvedSubtemplate}}",
                        confidence = TemplateInferenceConfidence.CONFIRMED
                    )
                }
            }
        }
        val nextCtx = ctx.copy(depth = ctx.depth + 1)
        walkNodes(node.targetNodes, nextCtx, session)
        for (entry in node.arguments.entries) {
            walkNodes(entry.rawNodes, nextCtx, session)
        }
    }

    private fun handleParserFunctionAst(
        call: WikitextAstNode.ParserFunctionCall,
        ctx: WalkContext,
        session: TemplateAnalysisSession
    ) {
        val funcName = call.normalizedName
        val allArgs = call.allArgs
        val nextDepth = ctx.depth + 1
        val sampleFirstArg = if (WikitextAstParser.isPureLiteral(call.firstArgNodes, allowNowiki = false)) {
            WikitextAstParser.extractPlainText(call.firstArgNodes, includeNowiki = false).trim().takeIf { it.isNotEmpty() }
        } else null
        val isKnownPreCheck = funcName in WikitextTemplateConstants.STANDARD_PASSTHROUGH_FUNCTIONS ||
            funcName in WikitextTemplateConstants.KNOWN_THBWIKI_UTILITY_FUNCTIONS ||
            funcName in WikitextTemplateConstants.KNOWN_DERIVATION_FUNCTIONS ||
            WikitextTemplateConstants.classifyParserFunction(funcName) != TemplateParserFunctionCategory.OTHER
        session.recordParserFunction(
            funcName = funcName,
            sampleFirstArg = sampleFirstArg,
            isKnown = isKnownPreCheck
        )

        when (funcName) {
            "color" -> {
                val colorArg = allArgs.getOrNull(0).orEmpty()
                session.extractReferencedParams(colorArg, ctx).forEach { p ->
                    session.touchParam(p, TemplateMetadataSource.WIKITEXT)?.typeHints?.add(TemplateParamTypeHint.COLOR)
                }
                allArgs.forEach { walkNodes(it, ctx.copy(depth = nextDepth), session) }
            }

            "#if" -> {
                val cond = allArgs.getOrNull(0).orEmpty()
                val thenBranch = allArgs.getOrNull(1).orEmpty()
                val elseBranch = allArgs.getOrNull(2).orEmpty()
                val condParams = session.extractReferencedParams(cond, ctx)
                val condVars = extractDirectVarReadsFromAst(cond)
                condParams.forEach { p ->
                    session.touchParam(p, TemplateMetadataSource.WIKITEXT)?.testedInCondition = true
                }
                walkNodes(cond, ctx.copy(insideConditionalBranch = true, depth = nextDepth), session)

                if (condParams.size == 1 &&
                    looksLikeMissingParamErrorAst(elseBranch) &&
                    !looksLikeMissingParamErrorAst(thenBranch)
                ) {
                    session.touchParam(condParams.first(), TemplateMetadataSource.WIKITEXT)?.errorWhenEmpty = true
                }

                val branchCtx = buildConditionalBranchCtx(ctx, condParams, condVars, funcName, nextDepth)
                walkNodes(thenBranch, branchCtx, session)
                walkNodes(elseBranch, branchCtx, session)
            }

            "#ifeq", "#ifexist", "#iferror" -> {
                val cond0 = allArgs.getOrNull(0).orEmpty()
                val cond1 = if (funcName == "#ifeq") allArgs.getOrNull(1).orEmpty() else emptyList()
                val condParams = (session.extractReferencedParams(cond0, ctx) +
                    session.extractReferencedParams(cond1, ctx)).distinct()
                val condVars = (extractDirectVarReadsFromAst(cond0) +
                    extractDirectVarReadsFromAst(cond1)).distinct()
                condParams.forEach { p ->
                    session.touchParam(p, TemplateMetadataSource.WIKITEXT)?.testedInCondition = true
                }
                val condCtx = ctx.copy(insideConditionalBranch = true, depth = nextDepth)
                val branchCtx = buildConditionalBranchCtx(ctx, condParams, condVars, funcName, nextDepth)
                if (funcName == "#ifeq") {
                    walkNodes(cond0, condCtx, session)
                    walkNodes(cond1, condCtx, session)
                    allArgs.drop(2).forEach { walkNodes(it, branchCtx, session) }
                } else {
                    walkNodes(cond0, condCtx, session)
                    allArgs.drop(1).forEach { walkNodes(it, branchCtx, session) }
                }
            }

            "#ifexpr" -> {
                val cond = allArgs.getOrNull(0).orEmpty()
                val condParams = session.extractReferencedParams(cond, ctx)
                val condVars = extractDirectVarReadsFromAst(cond)
                condParams.forEach { p ->
                    session.touchParam(p, TemplateMetadataSource.WIKITEXT)?.let { acc ->
                        acc.testedInCondition = true
                        acc.typeHints += TemplateParamTypeHint.NUMBER
                    }
                }
                walkNodes(cond, ctx.copy(insideConditionalBranch = true, depth = nextDepth), session)
                val branchCtx = buildConditionalBranchCtx(ctx, condParams, condVars, funcName, nextDepth)
                allArgs.drop(1).forEach { walkNodes(it, branchCtx, session) }
            }

            "#expr", "formatnum" -> {
                val expr = allArgs.getOrNull(0).orEmpty()
                session.extractReferencedParams(expr, ctx).forEach { p ->
                    session.touchParam(p, TemplateMetadataSource.WIKITEXT)?.typeHints?.add(TemplateParamTypeHint.NUMBER)
                }
                allArgs.forEach { walkNodes(it, ctx.copy(depth = nextDepth), session) }
            }

            "#time", "#timel" -> {
                val dateArg = allArgs.getOrNull(1).orEmpty()
                session.extractReferencedParams(dateArg, ctx).forEach { p ->
                    session.touchParam(p, TemplateMetadataSource.WIKITEXT)?.typeHints?.add(TemplateParamTypeHint.DATE)
                }
                allArgs.forEach { walkNodes(it, ctx.copy(depth = nextDepth), session) }
            }

            "#durage" -> {
                val dateArg = allArgs.getOrNull(0).orEmpty()
                session.extractReferencedParams(dateArg, ctx).forEach { p ->
                    session.touchParam(p, TemplateMetadataSource.WIKITEXT)?.typeHints?.add(TemplateParamTypeHint.DATE)
                }
                allArgs.forEach { walkNodes(it, ctx.copy(depth = nextDepth), session) }
            }

            "filepath" -> {
                val fileArg = allArgs.getOrNull(0).orEmpty()
                session.extractReferencedParams(fileArg, ctx).forEach { p ->
                    session.touchParam(p, TemplateMetadataSource.WIKITEXT)?.typeHints?.add(TemplateParamTypeHint.FILE)
                }
                allArgs.forEach { walkNodes(it, ctx.copy(depth = nextDepth), session) }
            }

            "#switch" -> {
                handleSwitchAst(call, allArgs, ctx, nextDepth, session)
            }

            "#param" -> {
                handleParamCheckAst(call, ctx, nextDepth, session)
            }

            "#rawparam" -> {
                val firstArg = call.firstArgNodes
                if (WikitextAstParser.isPureLiteral(firstArg, allowNowiki = false)) {
                    val rawName = WikitextAstParser.extractPlainText(firstArg, includeNowiki = false).trim()
                    if (rawName.isNotEmpty()) {
                        session.resolveParamNamesInContext(rawName, ctx).forEach { (resolved, binding) ->
                            val acc = session.touchParam(resolved, TemplateMetadataSource.WIKITEXT)
                            if (acc != null && binding != null) {
                                acc.isDynamicExpanded = true
                                if (binding.staticValues.isEmpty()) acc.isDynamicKey = true
                                if (acc.dynamicPattern == null) acc.dynamicPattern = rawName
                            }
                        }
                    }
                } else {
                    walkNodes(firstArg, ctx.copy(depth = nextDepth), session)
                }
                call.extraArguments.entries.forEach { walkNodes(it.rawNodes, ctx.copy(depth = nextDepth), session) }
            }

            "#vardefine", "#vardefineecho" -> {
                handleVarDefineAst(funcName, allArgs, ctx, nextDepth, session)
            }

            "#var", "#var_final", "#varexists" -> {
                handleVarReadAst(funcName, allArgs, ctx, nextDepth, session)
            }

            "#set", "#subobject" -> {
                handleSmwSetAst(funcName, call, ctx, nextDepth, session)
            }

            "#arraymap" -> {
                handleArrayMapAst(allArgs, ctx, nextDepth, session)
            }

            "#multimap" -> {
                handleMultiMapAst(allArgs, ctx, nextDepth, session)
            }

            "#countmap" -> {
                handleCountMapAst(allArgs, ctx, nextDepth, session)
            }

            "#multitem" -> {
                handleMultiItemAst(allArgs, ctx, nextDepth, session)
            }

            "#arraydefine" -> {
                handleArrayDefineAst(allArgs, ctx, nextDepth, session)
            }

            "#arrayprint" -> {
                handleArrayPrintAst(allArgs, ctx, nextDepth, session)
            }

            "#arrayindex" -> {
                // Arg 0 is array name, Arg 1 is index expression, Arg 2 is optional fallback.
                // Walk Arg 1 and Arg 2 cleanly so embedded `{{{param}}}`s are still discovered.
                allArgs.drop(1).forEach { walkNodes(it, ctx.copy(depth = nextDepth), session) }
            }

            "#arraydiff", "#arraymerge", "#arrayintersect", "#arrayunion" -> {
                val dstKey = WikitextAstParser.extractPlainText(allArgs.getOrNull(0).orEmpty(), includeNowiki = false).trim()
                if (dstKey.isNotEmpty() && dstKey !in session.arrayKeyToParam) {
                    val inheritedParam = allArgs.drop(1).firstNotNullOfOrNull { arg ->
                        val srcKey = WikitextAstParser.extractPlainText(arg, includeNowiki = false).trim()
                        session.arrayKeyToParam[srcKey]
                    }
                    if (inheritedParam != null) {
                        session.arrayKeyToParam[dstKey] = inheritedParam
                    }
                }
                allArgs.forEach { walkNodes(it, ctx.copy(depth = nextDepth), session) }
            }

            "#arraysize", "#arraysearch", "#arrayunique", "#arraysort", "#arrayslice", "#arrayreset" -> {
                allArgs.forEach { walkNodes(it, ctx.copy(depth = nextDepth), session) }
            }

            "#invoke" -> {
                handleInvokeAst(allArgs, ctx, nextDepth, session)
            }

            else -> {
                val isKnownPassthrough = funcName in WikitextTemplateConstants.STANDARD_PASSTHROUGH_FUNCTIONS ||
                    funcName in WikitextTemplateConstants.KNOWN_THBWIKI_UTILITY_FUNCTIONS
                if (!isKnownPassthrough) {
                    session.unknownParserFunctions += funcName
                }
                val childCtx = ctx.copy(
                    insideOpaqueParserFunction = ctx.insideOpaqueParserFunction || !isKnownPassthrough,
                    depth = nextDepth
                )
                allArgs.forEach { walkNodes(it, childCtx, session) }
            }
        }
    }

    private fun buildConditionalBranchCtx(
        ctx: WalkContext,
        condParams: List<String>,
        condVars: List<String>,
        funcName: String,
        nextDepth: Int
    ): WalkContext = ctx.copy(
        guardedParams = ctx.guardedParams + condParams,
        immediateGuardParams = when {
            condParams.isNotEmpty() -> condParams.toSet()
            condVars.isNotEmpty() -> emptySet()
            else -> ctx.immediateGuardParams
        },
        immediateGuardConstruct = when {
            condParams.isNotEmpty() || condVars.isNotEmpty() -> funcName
            else -> ctx.immediateGuardConstruct
        },
        immediateGuardVars = when {
            condVars.isNotEmpty() -> condVars.toSet()
            condParams.isNotEmpty() -> emptySet()
            else -> ctx.immediateGuardVars
        },
        insideConditionalBranch = true,
        depth = nextDepth
    )

    private fun handleSwitchAst(
        call: WikitextAstNode.ParserFunctionCall,
        allArgs: List<List<WikitextAstNode>>,
        ctx: WalkContext,
        nextDepth: Int,
        session: TemplateAnalysisSession
    ) {
        val targetExpr = allArgs.getOrNull(0).orEmpty()
        val targetParams = session.extractReferencedParams(targetExpr, ctx)
        val targetVars = extractDirectVarReadsFromAst(targetExpr)
        targetParams.forEach { p ->
            session.touchParam(p, TemplateMetadataSource.WIKITEXT)?.testedInCondition = true
        }
        walkNodes(targetExpr, ctx.copy(insideConditionalBranch = true, depth = nextDepth), session)

        val caseEntries = call.extraArguments.entries
        val enumKeys = linkedSetOf<String>()
        val branchCtx = buildConditionalBranchCtx(ctx, targetParams, targetVars, "#switch", nextDepth)

        for (i in caseEntries.indices) {
            val entry = caseEntries[i]
            if (entry.isNamed) {
                val keyNodes = entry.nameNodes.orEmpty()
                if (WikitextAstParser.isPureLiteral(keyNodes, allowNowiki = false)) {
                    val key = WikitextAstParser.extractPlainText(keyNodes, includeNowiki = false).trim()
                    if (isValidSwitchEnumKey(key)) enumKeys += key
                } else {
                    walkNodes(keyNodes, branchCtx, session)
                }
                walkNodes(entry.valueNodes, branchCtx, session)
            } else {
                if (i < caseEntries.lastIndex) {
                    if (WikitextAstParser.isPureLiteral(entry.rawNodes, allowNowiki = false)) {
                        val key = WikitextAstParser.extractPlainText(entry.rawNodes, includeNowiki = false).trim()
                        if (isValidSwitchEnumKey(key)) enumKeys += key
                    } else {
                        walkNodes(entry.rawNodes, branchCtx, session)
                    }
                } else {
                    walkNodes(entry.rawNodes, branchCtx, session)
                }
            }
        }
        if (enumKeys.isNotEmpty() && targetParams.size == 1) {
            session.touchParam(targetParams.first(), TemplateMetadataSource.WIKITEXT)?.enumValues?.addAll(enumKeys)
        }
    }

    /**
     * THBWiki `TemplateFunctions` `{{#param:参数1|参数2|...}}` is an active parameter-presence
     * switch (first arg may be `&` or `$` mode modifier), NEVER a deprecation marker.
     */
    private fun handleParamCheckAst(
        call: WikitextAstNode.ParserFunctionCall,
        ctx: WalkContext,
        nextDepth: Int,
        session: TemplateAnalysisSession
    ) {
        val paramEntries = listOf(
            WikitextAstParser.splitArgumentEntry(
                call.firstArgNodes,
                call.firstArgNodes.firstOrNull()?.startOffset ?: call.startOffset,
                call.firstArgNodes.lastOrNull()?.endOffset ?: call.endOffset
            )
        ) + call.extraArguments.entries

        for (idx in paramEntries.indices) {
            val entry = paramEntries[idx]
            val candidateNodes = if (entry.isNamed) entry.nameNodes.orEmpty() else entry.rawNodes
            if (WikitextAstParser.isPureLiteral(candidateNodes, allowNowiki = false)) {
                val candidateName = WikitextAstParser.extractPlainText(candidateNodes, includeNowiki = false).trim()
                if (candidateName.isEmpty()) continue
                if (idx == 0 && candidateName in WikitextTemplateConstants.PARAM_MODE_TOKENS) continue
                if (entry.isNamed && candidateName.lowercase() in WikitextTemplateConstants.PARAM_META_KEYS) {
                    walkNodes(entry.valueNodes, ctx.copy(depth = nextDepth), session)
                    continue
                }
                session.resolveParamNamesInContext(candidateName, ctx).forEach { (resolved, binding) ->
                    val acc = session.touchParam(resolved, TemplateMetadataSource.WIKITEXT)
                    if (acc != null) {
                        if (ctx.insideConditionalBranch) acc.seenInConditionalBranch = true
                        if (binding != null) {
                            acc.isDynamicExpanded = true
                            if (binding.staticValues.isEmpty()) acc.isDynamicKey = true
                            if (acc.dynamicPattern == null) acc.dynamicPattern = candidateName
                        }
                    }
                }
            } else {
                walkNodes(candidateNodes, ctx.copy(depth = nextDepth), session)
            }
            if (entry.isNamed) {
                walkNodes(entry.valueNodes, ctx.copy(depth = nextDepth), session)
            }
        }
    }

    private fun handleVarDefineAst(
        funcName: String,
        allArgs: List<List<WikitextAstNode>>,
        ctx: WalkContext,
        nextDepth: Int,
        session: TemplateAnalysisSession
    ) {
        val varNameNodes = allArgs.getOrNull(0).orEmpty()
        val valueNodes = allArgs.getOrNull(1).orEmpty()
        val varName = if (WikitextAstParser.isPureLiteral(varNameNodes, allowNowiki = false)) {
            WikitextAstParser.extractPlainText(varNameNodes, includeNowiki = false).trim()
        } else ""
        if (varName.isNotEmpty()) {
            session.recordVar(varName, true, TemplateMetadataSource.WIKITEXT)
            val valueParams = session.extractReferencedParams(valueNodes, ctx)
            val writeConf = if (ctx.insideOpaqueParserFunction || containsOpaqueParserCall(valueNodes)) {
                TemplateInferenceConfidence.INFERRED
            } else {
                TemplateInferenceConfidence.CONFIRMED
            }
            valueParams.forEach { p ->
                session.touchParam(p, TemplateMetadataSource.WIKITEXT)?.relatedVariables?.add(varName)
                session.recordVarWriter(varName, p, funcName, writeConf)
            }
            if (valueParams.isEmpty() && ctx.immediateGuardParams.isNotEmpty()) {
                ctx.immediateGuardParams.forEach { g ->
                    session.touchParam(g, TemplateMetadataSource.WIKITEXT)?.relatedVariables?.add(varName)
                    session.recordVarWriter(
                        varName,
                        g,
                        "${ctx.immediateGuardConstruct ?: "#if"}/$funcName",
                        TemplateInferenceConfidence.INFERRED
                    )
                }
            }
            extractDirectVarReadsFromAst(valueNodes).forEach { upstreamVar ->
                if (upstreamVar != varName) {
                    session.varToVar.getOrPut(upstreamVar) { linkedSetOf() }.add(varName)
                }
            }
        } else {
            walkNodes(varNameNodes, ctx.copy(depth = nextDepth), session)
        }
        walkNodes(valueNodes, ctx.copy(depth = nextDepth), session)
        allArgs.drop(2).forEach { walkNodes(it, ctx.copy(depth = nextDepth), session) }
    }

    private fun handleVarReadAst(
        funcName: String,
        allArgs: List<List<WikitextAstNode>>,
        ctx: WalkContext,
        nextDepth: Int,
        session: TemplateAnalysisSession
    ) {
        val varNameNodes = allArgs.getOrNull(0).orEmpty()
        val resolvedVarName = if (WikitextAstParser.isPureLiteral(varNameNodes, allowNowiki = false)) {
            WikitextAstParser.extractPlainText(varNameNodes, includeNowiki = false).trim()
        } else ""
        if (resolvedVarName.isNotEmpty()) {
            session.recordVar(resolvedVarName, false, TemplateMetadataSource.WIKITEXT)
            val defaultArg = allArgs.getOrNull(1).orEmpty()
            if (defaultArg.isNotEmpty()) {
                val readConf = if (ctx.insideOpaqueParserFunction) {
                    TemplateInferenceConfidence.INFERRED
                } else {
                    TemplateInferenceConfidence.CONFIRMED
                }
                session.extractReferencedParams(defaultArg, ctx).forEach { p ->
                    session.recordVarReader(resolvedVarName, p, funcName, readConf)
                }
            }
        } else {
            walkNodes(varNameNodes, ctx.copy(depth = nextDepth), session)
        }
        allArgs.drop(1).forEach { walkNodes(it, ctx.copy(depth = nextDepth), session) }
    }

    private fun handleSmwSetAst(
        funcName: String,
        call: WikitextAstNode.ParserFunctionCall,
        ctx: WalkContext,
        nextDepth: Int,
        session: TemplateAnalysisSession
    ) {
        val firstEntry = WikitextAstParser.splitArgumentEntry(
            call.firstArgNodes,
            call.firstArgNodes.firstOrNull()?.startOffset ?: call.startOffset,
            call.firstArgNodes.lastOrNull()?.endOffset ?: call.endOffset
        )
        val entries = if (funcName == "#subobject" && !firstEntry.isNamed) {
            call.extraArguments.entries
        } else {
            listOf(firstEntry) + call.extraArguments.entries
        }
        var lastBoundParams: List<String> = emptyList()
        for (entry in entries) {
            if (entry.isNamed && WikitextAstParser.isPureLiteral(entry.nameNodes.orEmpty(), allowNowiki = false)) {
                val lhs = WikitextAstParser.extractPlainText(entry.nameNodes.orEmpty(), includeNowiki = false).trim()
                if (lhs.equals("+sep", ignoreCase = true)) {
                    val (sep, sepConf) = resolveAstDelimiter(entry.valueNodes, defaultWhenEmpty = ",")
                    if (!sep.isNullOrEmpty()) {
                        lastBoundParams.forEach { p ->
                            session.touchParam(p, TemplateMetadataSource.WIKITEXT)?.let { acc ->
                                acc.isList = true
                                if (acc.listDelimiter.isNullOrBlank()) {
                                    acc.listDelimiter = sep
                                    acc.delimiterConfidence = sepConf
                                }
                                acc.typeHints += TemplateParamTypeHint.LIST
                            }
                        }
                    }
                } else if (!lhs.startsWith("+") && lhs.isNotEmpty()) {
                    val refParams = session.extractReferencedParams(entry.valueNodes, ctx)
                    session.recordSmw(lhs, refParams, true)
                    lastBoundParams = refParams
                }
                walkNodes(entry.valueNodes, ctx.copy(depth = nextDepth), session)
            } else {
                walkNodes(entry.rawNodes, ctx.copy(depth = nextDepth), session)
            }
        }
    }

    private fun handleArrayMapAst(
        allArgs: List<List<WikitextAstNode>>,
        ctx: WalkContext,
        nextDepth: Int,
        session: TemplateAnalysisSession
    ) {
        val listNodes = allArgs.getOrNull(0).orEmpty()
        val delimNodes = allArgs.getOrNull(1).orEmpty()
        val placeholderNodes = allArgs.getOrNull(2).orEmpty()
        val formulaNodes = allArgs.getOrNull(3).orEmpty()

        val (delim, delimConf) = resolveAstDelimiter(delimNodes, defaultWhenEmpty = ",")
        val effectiveDelim = delim ?: ","
        val placeholder = if (WikitextAstParser.isPureLiteral(placeholderNodes, allowNowiki = false)) {
            WikitextAstParser.extractPlainText(placeholderNodes, includeNowiki = false).trim()
        } else ""

        val listParams = session.extractReferencedParams(listNodes, ctx)
        walkNodes(listNodes, ctx.copy(depth = nextDepth), session)
        walkNodes(delimNodes, ctx.copy(depth = nextDepth), session)

        val isStaticList = listParams.isEmpty() && WikitextAstParser.isPureLiteral(listNodes, allowNowiki = false)
        val listText = if (isStaticList) {
            WikitextAstParser.extractPlainText(listNodes, includeNowiki = false).trim()
        } else ""
        val staticItems = if (isStaticList && listText.isNotEmpty() && !delim.isNullOrEmpty()) {
            listText.split(effectiveDelim).map { it.trim() }.filter { it.isNotEmpty() }
        } else {
            emptyList()
        }

        val boundParam = listParams.firstOrNull()
        if (boundParam != null) {
            markListParam(boundParam, delim, delimConf, delimNodes, "#arraymap", ctx, session)
        }

        session.arrayLoops += TemplateArrayLoopInfo(
            kind = TemplateArrayLoopKind.ARRAYMAP,
            targetOrKey = boundParam ?: listText.take(40),
            delimiter = delim.orEmpty(),
            placeholder = placeholder,
            staticItems = staticItems,
            boundParam = boundParam
        )

        val binding = if (placeholder.isNotEmpty()) {
            ArrayMapBinding(
                placeholder = placeholder,
                staticValues = staticItems,
                sourceParam = boundParam
            )
        } else null

        val innerCtx = ctx.copy(
            arrayBindings = if (binding != null) ctx.arrayBindings + binding else ctx.arrayBindings,
            depth = nextDepth
        )
        walkNodes(formulaNodes, innerCtx, session)
        allArgs.drop(4).forEach { walkNodes(it, ctx.copy(depth = nextDepth), session) }
    }

    private fun handleMultiMapAst(
        allArgs: List<List<WikitextAstNode>>,
        ctx: WalkContext,
        nextDepth: Int,
        session: TemplateAnalysisSession
    ) {
        if (allArgs.size < 4) {
            allArgs.forEach { walkNodes(it, ctx.copy(depth = nextDepth), session) }
            return
        }

        // Detect THBWiki TemplateFunctions Form B:
        // `{{#multimap: | formula | outSep | list1 | delim1 | ph1 | list2 | delim2 | ph2 | ... }}`
        val arg0Blank = WikitextAstParser.extractPlainText(allArgs[0], includeNowiki = false).isBlank() &&
            !containsParamRef(allArgs[0])
        val isFormB = arg0Blank && allArgs.size >= 6

        val triples = mutableListOf<Triple<List<WikitextAstNode>, List<WikitextAstNode>, String>>()
        val formulaNodes: List<WikitextAstNode>
        val trailingStartIdx: Int

        if (isFormB) {
            formulaNodes = allArgs[1]
            // allArgs[2] is output separator
            walkNodes(allArgs[2], ctx.copy(depth = nextDepth), session)
            var idx = 3
            while (idx + 2 < allArgs.size) {
                val ph = WikitextAstParser.extractPlainText(allArgs[idx + 2], includeNowiki = false).trim()
                triples += Triple(allArgs[idx], allArgs[idx + 1], ph)
                idx += 3
            }
            trailingStartIdx = idx
        } else {
            val ph1 = WikitextAstParser.extractPlainText(allArgs[2], includeNowiki = false).trim()
            val ph2 = if (allArgs.size >= 7) {
                WikitextAstParser.extractPlainText(allArgs[5], includeNowiki = false).trim()
            } else ""
            val formulaCandidate = if (allArgs.size >= 7) renderRawSliceHint(allArgs[6]) else ""
            val isTwoTriples = allArgs.size >= 7 &&
                ph1.length in 1..8 &&
                ph2.length in 1..8 &&
                (formulaCandidate.contains(ph1) || formulaCandidate.contains(ph2))

            val formulaIndex: Int
            if (isTwoTriples) {
                triples += Triple(allArgs[0], allArgs[1], ph1)
                triples += Triple(allArgs[3], allArgs[4], ph2)
                formulaIndex = 6
            } else {
                triples += Triple(allArgs[0], allArgs[1], ph1)
                formulaIndex = 3
            }
            formulaNodes = allArgs.getOrNull(formulaIndex).orEmpty()
            trailingStartIdx = formulaIndex + 1
        }

        val bindings = mutableListOf<ArrayMapBinding>()
        for ((listNodes, delimNodes, placeholder) in triples) {
            val (delim, delimConf) = resolveAstDelimiter(delimNodes, defaultWhenEmpty = ",")
            val effectiveDelim = delim ?: ","
            val listParams = session.extractReferencedParams(listNodes, ctx)
            walkNodes(listNodes, ctx.copy(depth = nextDepth), session)
            walkNodes(delimNodes, ctx.copy(depth = nextDepth), session)

            val isStaticList = listParams.isEmpty() && WikitextAstParser.isPureLiteral(listNodes, allowNowiki = false)
            val listText = if (isStaticList) {
                WikitextAstParser.extractPlainText(listNodes, includeNowiki = false).trim()
            } else ""
            val staticItems = if (isStaticList && listText.isNotEmpty() && !delim.isNullOrEmpty()) {
                listText.split(effectiveDelim).map { it.trim() }.filter { it.isNotEmpty() }
            } else {
                emptyList()
            }
            val boundParam = listParams.firstOrNull()
            if (boundParam != null) {
                markListParam(boundParam, delim, delimConf, delimNodes, "#multimap", ctx, session)
            }
            session.arrayLoops += TemplateArrayLoopInfo(
                kind = TemplateArrayLoopKind.MULTIMAP,
                targetOrKey = boundParam ?: listText.take(40),
                delimiter = delim.orEmpty(),
                placeholder = placeholder,
                staticItems = staticItems,
                boundParam = boundParam
            )
            if (placeholder.isNotEmpty()) {
                bindings += ArrayMapBinding(
                    placeholder = placeholder,
                    staticValues = staticItems,
                    sourceParam = boundParam
                )
            }
        }

        walkNodes(
            formulaNodes,
            ctx.copy(
                arrayBindings = ctx.arrayBindings + bindings,
                depth = nextDepth
            ),
            session
        )
        allArgs.drop(trailingStartIdx).forEach { walkNodes(it, ctx.copy(depth = nextDepth), session) }
    }

    /**
     * THBWiki `TemplateFunctions` `{{#countmap: placeholder | pattern | sep | start | end | step }}`.
     */
    private fun handleCountMapAst(
        allArgs: List<List<WikitextAstNode>>,
        ctx: WalkContext,
        nextDepth: Int,
        session: TemplateAnalysisSession
    ) {
        val placeholderNodes = allArgs.getOrNull(0).orEmpty()
        val patternNodes = allArgs.getOrNull(1).orEmpty()
        val sepNodes = allArgs.getOrNull(2).orEmpty()
        val startNodes = allArgs.getOrNull(3).orEmpty()
        val endNodes = allArgs.getOrNull(4).orEmpty()
        val stepNodes = allArgs.getOrNull(5).orEmpty()

        val placeholder = if (WikitextAstParser.isPureLiteral(placeholderNodes, allowNowiki = false)) {
            WikitextAstParser.extractPlainText(placeholderNodes, includeNowiki = false).trim()
        } else ""

        // Walk separator and bounds first so parameters like `{{{图片数}}}` are discovered
        walkNodes(sepNodes, ctx.copy(depth = nextDepth), session)
        walkNodes(startNodes, ctx.copy(depth = nextDepth), session)
        walkNodes(endNodes, ctx.copy(depth = nextDepth), session)
        walkNodes(stepNodes, ctx.copy(depth = nextDepth), session)

        val startInt = parseOptionalInt(startNodes, defaultWhenBlank = 1)
        val endInt = parseOptionalInt(endNodes, defaultWhenBlank = null)
        val stepInt = parseOptionalInt(stepNodes, defaultWhenBlank = 1)

        val staticValues = buildCountMapRange(startInt, endInt, stepInt)
        val rangeHint = if (staticValues.isEmpty()) {
            val s = renderRawSliceHint(startNodes).ifBlank { "1" }
            val e = renderRawSliceHint(endNodes).ifBlank { "?" }
            "$s..$e"
        } else {
            null
        }

        val sepText = WikitextAstParser.extractPlainText(sepNodes, includeNowiki = false).trim()
        session.arrayLoops += TemplateArrayLoopInfo(
            kind = TemplateArrayLoopKind.COUNTMAP,
            targetOrKey = placeholder.ifBlank { "@" },
            delimiter = sepText,
            placeholder = placeholder,
            staticItems = staticValues
        )

        val binding = if (placeholder.isNotEmpty()) {
            ArrayMapBinding(
                placeholder = placeholder,
                staticValues = staticValues,
                sourceParam = null,
                rangeHint = rangeHint
            )
        } else null

        val innerCtx = ctx.copy(
            arrayBindings = if (binding != null) ctx.arrayBindings + binding else ctx.arrayBindings,
            depth = nextDepth
        )
        walkNodes(patternNodes, innerCtx, session)
        allArgs.drop(6).forEach { walkNodes(it, ctx.copy(depth = nextDepth), session) }
    }

    /**
     * THBWiki `TemplateFunctions` `{{#multitem: templateName | format | sep | mode | list1 | delim1 | arg1 | ... }}`.
     */
    private fun handleMultiItemAst(
        allArgs: List<List<WikitextAstNode>>,
        ctx: WalkContext,
        nextDepth: Int,
        session: TemplateAnalysisSession
    ) {
        val tplNodes = allArgs.getOrNull(0).orEmpty()
        var subtemplateName: String? = null
        if (WikitextAstParser.isPureLiteral(tplNodes, allowNowiki = false)) {
            val rawTpl = WikitextAstParser.extractPlainText(tplNodes, includeNowiki = false).trim()
            val cleanTpl = WikitextTemplateAnalyzer.normalizeTemplateName(rawTpl)
            if (cleanTpl.isNotEmpty() &&
                cleanTpl.uppercase() !in WikitextTemplateConstants.MAGIC_WORD_NAMES &&
                !cleanTpl.startsWith("/")
            ) {
                session.subtemplateCounts[cleanTpl] = (session.subtemplateCounts[cleanTpl] ?: 0) + 1
                subtemplateName = cleanTpl
            }
        }
        walkNodes(tplNodes, ctx.copy(depth = nextDepth), session)
        allArgs.getOrNull(1)?.let { walkNodes(it, ctx.copy(depth = nextDepth), session) }
        allArgs.getOrNull(2)?.let { walkNodes(it, ctx.copy(depth = nextDepth), session) }
        allArgs.getOrNull(3)?.let { walkNodes(it, ctx.copy(depth = nextDepth), session) }

        var idx = 4
        while (idx < allArgs.size) {
            val listNodes = allArgs[idx]
            val delimNodes = allArgs.getOrNull(idx + 1).orEmpty()
            val argNameNodes = allArgs.getOrNull(idx + 2).orEmpty()
            val (delim, delimConf) = resolveAstDelimiter(delimNodes, defaultWhenEmpty = ",")
            val listParams = session.extractReferencedParams(listNodes, ctx)
            walkNodes(listNodes, ctx.copy(depth = nextDepth), session)
            walkNodes(delimNodes, ctx.copy(depth = nextDepth), session)
            walkNodes(argNameNodes, ctx.copy(depth = nextDepth), session)

            for (p in listParams) {
                markListParam(p, delim, delimConf, delimNodes, "#multitem", ctx, session)
                if (subtemplateName != null && !ctx.insideOpaqueParserFunction) {
                    session.recordDataFlow(
                        fromKind = TemplateFlowEndpointKind.PARAM,
                        fromName = p,
                        toKind = TemplateFlowEndpointKind.SUBTEMPLATE,
                        toName = subtemplateName,
                        viaConstruct = "{{$subtemplateName}}",
                        confidence = TemplateInferenceConfidence.CONFIRMED
                    )
                }
            }
            idx += 3
        }
    }

    private fun handleArrayDefineAst(
        allArgs: List<List<WikitextAstNode>>,
        ctx: WalkContext,
        nextDepth: Int,
        session: TemplateAnalysisSession
    ) {
        val keyNodes = allArgs.getOrNull(0).orEmpty()
        val valuesNodes = allArgs.getOrNull(1).orEmpty()
        val delimNodes = allArgs.getOrNull(2).orEmpty()
        val arrayKey = if (WikitextAstParser.isPureLiteral(keyNodes, allowNowiki = false)) {
            WikitextAstParser.extractPlainText(keyNodes, includeNowiki = false).trim()
        } else ""
        val (delim, delimConf) = resolveAstDelimiter(delimNodes, defaultWhenEmpty = ",")
        val effectiveDelim = delim ?: ","
        val refParams = session.extractReferencedParams(valuesNodes, ctx)
        val boundParam = refParams.firstOrNull()
        val isStaticList = refParams.isEmpty() && WikitextAstParser.isPureLiteral(valuesNodes, allowNowiki = false)
        val staticItems = if (isStaticList && !delim.isNullOrEmpty()) {
            val rawList = WikitextAstParser.extractPlainText(valuesNodes, includeNowiki = false).trim()
            if (rawList.isEmpty()) {
                emptyList()
            } else {
                val parts = rawList.split(effectiveDelim).map { it.trim() }
                if (rawList.startsWith(effectiveDelim)) {
                    listOf("") + parts.drop(1).filter { it.isNotEmpty() }
                } else {
                    parts.filter { it.isNotEmpty() }
                }
            }
        } else {
            emptyList()
        }

        if (boundParam != null) {
            if (arrayKey.isNotEmpty()) {
                session.arrayKeyToParam[arrayKey] = boundParam
            }
            markListParam(boundParam, delim, delimConf, delimNodes, "#arraydefine", ctx, session)
        } else if (arrayKey.isNotEmpty() && staticItems.isNotEmpty()) {
            session.arrayKeyToStaticItems[arrayKey] = staticItems
        }

        session.arrayLoops += TemplateArrayLoopInfo(
            kind = TemplateArrayLoopKind.ARRAYDEFINE,
            targetOrKey = arrayKey.ifBlank { boundParam.orEmpty() },
            delimiter = delim.orEmpty(),
            staticItems = staticItems,
            boundParam = boundParam
        )
        walkNodes(valuesNodes, ctx.copy(depth = nextDepth), session)
        walkNodes(delimNodes, ctx.copy(depth = nextDepth), session)
        allArgs.drop(3).forEach { walkNodes(it, ctx.copy(depth = nextDepth), session) }
    }

    private fun handleArrayPrintAst(
        allArgs: List<List<WikitextAstNode>>,
        ctx: WalkContext,
        nextDepth: Int,
        session: TemplateAnalysisSession
    ) {
        val keyNodes = allArgs.getOrNull(0).orEmpty()
        val outDelimNodes = allArgs.getOrNull(1).orEmpty()
        val placeholderNodes = allArgs.getOrNull(2).orEmpty()
        val patternNodes = allArgs.getOrNull(3).orEmpty()
        val arrayKey = WikitextAstParser.extractPlainText(keyNodes, includeNowiki = false).trim()
        val outDelim = WikitextAstParser.extractPlainText(outDelimNodes, includeNowiki = false).trim()
        val subjectPlaceholder = WikitextAstParser.extractPlainText(placeholderNodes, includeNowiki = false).trim()
        val boundParam = session.arrayKeyToParam[arrayKey]
        val staticItems = session.arrayKeyToStaticItems[arrayKey].orEmpty()

        session.arrayLoops += TemplateArrayLoopInfo(
            kind = TemplateArrayLoopKind.ARRAYPRINT,
            targetOrKey = arrayKey,
            delimiter = outDelim,
            placeholder = subjectPlaceholder,
            staticItems = staticItems,
            boundParam = boundParam
        )

        val binding = if (subjectPlaceholder.isNotEmpty() &&
            (boundParam != null || staticItems.isNotEmpty() || arrayKey.isNotEmpty())
        ) {
            ArrayMapBinding(
                placeholder = subjectPlaceholder,
                staticValues = staticItems,
                sourceParam = boundParam
            )
        } else null
        val innerCtx = ctx.copy(
            arrayBindings = if (binding != null) ctx.arrayBindings + binding else ctx.arrayBindings,
            depth = nextDepth
        )
        walkNodes(patternNodes, innerCtx, session)
        allArgs.drop(4).forEach { walkNodes(it, ctx.copy(depth = nextDepth), session) }
    }

    private fun handleInvokeAst(
        allArgs: List<List<WikitextAstNode>>,
        ctx: WalkContext,
        nextDepth: Int,
        session: TemplateAnalysisSession
    ) {
        val modNodes = allArgs.getOrNull(0).orEmpty()
        val fnNodes = allArgs.getOrNull(1).orEmpty()
        val modName = if (WikitextAstParser.isPureLiteral(modNodes, allowNowiki = false)) {
            WikitextTemplateAnalyzer.normalizeModuleName(
                WikitextAstParser.extractPlainText(modNodes, includeNowiki = false)
            )
        } else ""
        val fnName = if (WikitextAstParser.isPureLiteral(fnNodes, allowNowiki = false)) {
            WikitextAstParser.extractPlainText(fnNodes, includeNowiki = false).trim()
        } else ""
        val explicitArgs = allArgs.drop(2)
            .map { renderRawSliceHint(it) }
            .filter { it.isNotEmpty() }
        val passedParams = linkedSetOf<String>()
        val passedVars = linkedSetOf<String>()
        for (argNodes in allArgs.drop(2)) {
            passedParams.addAll(session.extractReferencedParams(argNodes, ctx))
            passedVars.addAll(extractDirectVarReadsFromAst(argNodes))
        }
        if (modName.isNotEmpty()) {
            val targetId = if (fnName.isNotEmpty()) "$modName#$fnName" else modName
            session.luaInvocations += TemplateLuaInvocation(
                moduleName = modName,
                fullModuleTitle = "模块:$modName",
                functionName = fnName,
                explicitArgs = explicitArgs,
                passedParams = passedParams.toList(),
                hasLoadedSource = modName in session.normalizedLuaMap
            )
            if (!ctx.insideOpaqueParserFunction) {
                for (p in passedParams) {
                    session.recordDataFlow(
                        fromKind = TemplateFlowEndpointKind.PARAM,
                        fromName = p,
                        toKind = TemplateFlowEndpointKind.LUA_MODULE,
                        toName = targetId,
                        viaConstruct = "#invoke:$modName",
                        confidence = TemplateInferenceConfidence.CONFIRMED
                    )
                }
                for (v in passedVars) {
                    session.recordDataFlow(
                        fromKind = TemplateFlowEndpointKind.VARIABLE,
                        fromName = v,
                        toKind = TemplateFlowEndpointKind.LUA_MODULE,
                        toName = targetId,
                        viaConstruct = "#invoke:$modName",
                        confidence = TemplateInferenceConfidence.CONFIRMED
                    )
                }
            }
        }
        allArgs.drop(2).forEach { walkNodes(it, ctx.copy(depth = nextDepth), session) }
    }

    private fun markListParam(
        boundParam: String,
        delim: String?,
        delimConf: TemplateInferenceConfidence,
        delimNodes: List<WikitextAstNode>,
        construct: String,
        ctx: WalkContext,
        session: TemplateAnalysisSession
    ) {
        session.touchParam(boundParam, TemplateMetadataSource.WIKITEXT)?.let { acc ->
            acc.isList = true
            if (acc.listDelimiter.isNullOrBlank() && !delim.isNullOrEmpty()) {
                acc.listDelimiter = delim
                acc.delimiterConfidence = delimConf
            }
            acc.typeHints += TemplateParamTypeHint.LIST
        }
        session.extractReferencedParams(delimNodes, ctx).forEach { delimParam ->
            if (delimParam != boundParam) {
                session.recordDependency(
                    delimParam,
                    boundParam,
                    ParamDependencyKind.DERIVES,
                    null,
                    construct,
                    TemplateInferenceConfidence.INFERRED
                )
            }
        }
    }

    private fun inspectWikiLinkSemantics(
        link: WikitextAstNode.WikiLink,
        ctx: WalkContext,
        session: TemplateAnalysisSession
    ) {
        val targetNodes = link.targetNodes
        if (targetNodes.isEmpty()) return

        val smwSplit = splitTopLevelDoubleColon(targetNodes)
        if (smwSplit != null) {
            val (propNodes, valNodes) = smwSplit
            if (WikitextAstParser.isPureLiteral(propNodes, allowNowiki = false)) {
                val propName = WikitextAstParser.extractPlainText(propNodes, includeNowiki = false).trim()
                if (propName.isNotEmpty()) {
                    val refParams = session.extractReferencedParams(valNodes, ctx)
                    session.recordSmw(propName, refParams, false)
                }
            }
            return
        }

        val leadingText = extractLeadingTextPrefix(targetNodes)
        when {
            startsWithFilePrefix(leadingText) -> {
                val afterNs = stripLeadingNamespaceFromNodes(targetNodes)
                session.extractReferencedParams(afterNs, ctx).forEach { p ->
                    session.touchParam(p, TemplateMetadataSource.WIKITEXT)?.typeHints?.add(TemplateParamTypeHint.FILE)
                }
            }
            startsWithCategoryPrefix(leadingText) -> {
                val afterNs = stripLeadingNamespaceFromNodes(targetNodes)
                session.extractReferencedParams(afterNs, ctx).forEach { p ->
                    session.touchParam(p, TemplateMetadataSource.WIKITEXT)?.typeHints?.add(TemplateParamTypeHint.CATEGORY)
                }
            }
            else -> {
                session.extractReferencedParams(targetNodes, ctx).forEach { p ->
                    session.touchParam(p, TemplateMetadataSource.WIKITEXT)?.typeHints?.add(TemplateParamTypeHint.WIKI_PAGE)
                }
            }
        }
    }

    // --- Pure AST & expression helpers ---

    private fun parseOptionalInt(nodes: List<WikitextAstNode>, defaultWhenBlank: Int?): Int? {
        if (nodes.isEmpty()) return defaultWhenBlank
        if (!WikitextAstParser.isPureLiteral(nodes, allowNowiki = false)) return null
        val text = WikitextAstParser.extractPlainText(nodes, includeNowiki = false).trim()
        if (text.isEmpty()) return defaultWhenBlank
        return text.toIntOrNull()
    }

    private fun buildCountMapRange(start: Int?, end: Int?, step: Int?): List<String> {
        if (start == null || end == null || step == null || step == 0) return emptyList()
        val out = mutableListOf<String>()
        var cur = start
        if (step > 0) {
            while (cur <= end && out.size < WikitextTemplateConstants.MAX_DYNAMIC_EXPANSION_VALUES) {
                out += cur.toString()
                cur += step
            }
            if (cur <= end) return emptyList()
        } else {
            while (cur >= end && out.size < WikitextTemplateConstants.MAX_DYNAMIC_EXPANSION_VALUES) {
                out += cur.toString()
                cur += step
            }
            if (cur >= end) return emptyList()
        }
        return out
    }

    private fun resolveAstDelimiter(
        nodes: List<WikitextAstNode>,
        defaultWhenEmpty: String? = null
    ): Pair<String?, TemplateInferenceConfidence> {
        val significant = nodes.filterNot { it is WikitextAstNode.Comment }
        if (significant.isEmpty()) {
            return if (defaultWhenEmpty != null) {
                defaultWhenEmpty to TemplateInferenceConfidence.CONFIRMED
            } else {
                null to TemplateInferenceConfidence.UNKNOWN
            }
        }

        if (WikitextAstParser.isPureLiteral(significant, allowNowiki = true)) {
            val raw = WikitextAstParser.extractPlainText(significant, includeNowiki = true)
            val normalized = normalizeDelimiter(raw)
            return if (normalized.isEmpty()) {
                if (defaultWhenEmpty != null) defaultWhenEmpty to TemplateInferenceConfidence.CONFIRMED
                else null to TemplateInferenceConfidence.UNKNOWN
            } else {
                normalized to TemplateInferenceConfidence.CONFIRMED
            }
        }

        val trimmedNodes = significant.filterNot { it is WikitextAstNode.Text && it.content.isBlank() }
        if (trimmedNodes.size == 1) {
            when (val single = trimmedNodes[0]) {
                is WikitextAstNode.TemplateParamRef -> {
                    val (litDef, defConf) = extractLiteralDefault(single.defaultNodes)
                    return if (litDef != null && defConf == TemplateInferenceConfidence.CONFIRMED) {
                        litDef to TemplateInferenceConfidence.INFERRED
                    } else {
                        null to TemplateInferenceConfidence.UNKNOWN
                    }
                }
                is WikitextAstNode.TemplateCall -> {
                    if (single.arguments.entries.isEmpty() &&
                        WikitextAstParser.isPureLiteral(single.targetNodes, allowNowiki = false)
                    ) {
                        val target = WikitextAstParser.extractPlainText(single.targetNodes, includeNowiki = false).trim()
                        if (target == "!") return "|" to TemplateInferenceConfidence.CONFIRMED
                    }
                }
                else -> Unit
            }
        }
        return null to TemplateInferenceConfidence.UNKNOWN
    }

    private fun extractLiteralDefault(
        defaultNodes: List<WikitextAstNode>?
    ): Pair<String?, TemplateInferenceConfidence> {
        if (defaultNodes.isNullOrEmpty()) return null to TemplateInferenceConfidence.UNKNOWN
        if (!WikitextAstParser.isPureLiteral(defaultNodes, allowNowiki = true)) {
            return null to TemplateInferenceConfidence.UNKNOWN
        }
        val raw = WikitextAstParser.extractPlainText(defaultNodes, includeNowiki = true)
            .trim('\r', '\n')
        if (raw.isBlank() || raw.length > 48 || raw.contains('\n') || raw.contains('\r')) {
            return null to TemplateInferenceConfidence.UNKNOWN
        }
        return raw to TemplateInferenceConfidence.CONFIRMED
    }

    private fun extractDirectVarReadsFromAst(nodes: List<WikitextAstNode>): List<String> {
        val out = linkedSetOf<String>()
        fun visit(list: List<WikitextAstNode>, depth: Int) {
            if (depth > 8) return
            for (n in list) {
                when (n) {
                    is WikitextAstNode.ParserFunctionCall -> {
                        if ((n.normalizedName == "#var" ||
                                n.normalizedName == "#var_final" ||
                                n.normalizedName == "#varexists") &&
                            WikitextAstParser.isPureLiteral(n.firstArgNodes, allowNowiki = false)
                        ) {
                            val name = WikitextAstParser.extractPlainText(n.firstArgNodes, includeNowiki = false).trim()
                            if (name.isNotEmpty() && !name.contains('\n')) out += name
                        }
                        n.allArgs.forEach { visit(it, depth + 1) }
                    }
                    is WikitextAstNode.TemplateParamRef -> n.defaultNodes?.let { visit(it, depth + 1) }
                    is WikitextAstNode.TemplateCall -> n.arguments.entries.forEach { visit(it.rawNodes, depth + 1) }
                    else -> Unit
                }
            }
        }
        visit(nodes, 0)
        return out.toList()
    }

    private fun extractDirectFallbackParams(
        defaultNodes: List<WikitextAstNode>,
        ctx: WalkContext,
        session: TemplateAnalysisSession
    ): Pair<List<String>, TemplateInferenceConfidence>? {
        val significant = defaultNodes.filterNot {
            it is WikitextAstNode.Comment || (it is WikitextAstNode.Text && it.content.isBlank())
        }
        if (significant.isEmpty()) return null

        if (significant.size == 1 && significant[0] is WikitextAstNode.TemplateParamRef) {
            val inner = significant[0] as WikitextAstNode.TemplateParamRef
            if (WikitextAstParser.isPureLiteral(inner.nameNodes, allowNowiki = false)) {
                val rawName = WikitextAstParser.extractPlainText(inner.nameNodes, includeNowiki = false).trim()
                val names = session.resolveParamNamesInContext(rawName, ctx)
                    .map { it.first }
                    .filter { it.isNotEmpty() && !it.contains("{{") }
                if (names.isNotEmpty()) {
                    return names to TemplateInferenceConfidence.CONFIRMED
                }
            }
            return null
        }

        val hasParserFn = significant.any { it is WikitextAstNode.ParserFunctionCall || it is WikitextAstNode.TemplateCall }
        if (hasParserFn) return null
        val names = linkedSetOf<String>()
        for (n in significant) {
            if (n is WikitextAstNode.TemplateParamRef && WikitextAstParser.isPureLiteral(n.nameNodes, allowNowiki = false)) {
                val rawName = WikitextAstParser.extractPlainText(n.nameNodes, includeNowiki = false).trim()
                session.resolveParamNamesInContext(rawName, ctx).forEach { (resolved, _) ->
                    if (resolved.isNotEmpty() && !resolved.contains("{{")) names += resolved
                }
            }
        }
        return if (names.isNotEmpty()) names.toList() to TemplateInferenceConfidence.INFERRED else null
    }

    private fun extractDerivedDefaultParams(
        defaultNodes: List<WikitextAstNode>,
        ctx: WalkContext,
        session: TemplateAnalysisSession
    ): List<Triple<String, String, TemplateInferenceConfidence>> {
        val results = mutableListOf<Triple<String, String, TemplateInferenceConfidence>>()
        fun scan(nodes: List<WikitextAstNode>, depth: Int) {
            if (depth > 8) return
            for (n in nodes) {
                if (n is WikitextAstNode.ParserFunctionCall) {
                    val fn = n.normalizedName
                    if (fn in WikitextTemplateConstants.KNOWN_DERIVATION_FUNCTIONS) {
                        val conf = if (fn in WikitextTemplateConstants.HIGH_CONFIDENCE_DERIVATION_FUNCTIONS) {
                            TemplateInferenceConfidence.CONFIRMED
                        } else {
                            TemplateInferenceConfidence.INFERRED
                        }
                        val safeArgs = n.allArgs.filterNot(::containsOpaqueParserCall)
                        for (arg in safeArgs) {
                            session.extractReferencedParams(arg, ctx).forEach { src ->
                                results += Triple(src, fn, conf)
                            }
                        }
                    }
                }
            }
        }
        scan(defaultNodes, 0)
        return results
    }

    private fun containsOpaqueParserCall(nodes: List<WikitextAstNode>, depth: Int = 0): Boolean {
        if (depth > 8) return false
        for (n in nodes) {
            when (n) {
                is WikitextAstNode.ParserFunctionCall -> {
                    val fn = n.normalizedName
                    val isKnown = fn in WikitextTemplateConstants.KNOWN_DERIVATION_FUNCTIONS ||
                        fn in WikitextTemplateConstants.STANDARD_PASSTHROUGH_FUNCTIONS ||
                        fn in WikitextTemplateConstants.KNOWN_THBWIKI_UTILITY_FUNCTIONS ||
                        fn == "#var" || fn == "#var_final" || fn == "#varexists" ||
                        fn == "#vardefine" || fn == "#vardefineecho" ||
                        fn == "#arraymap" || fn == "#multimap" || fn == "#countmap" || fn == "#multitem" ||
                        fn == "#arraydefine" || fn == "#arrayprint" || fn == "#arrayindex" ||
                        fn == "#arraysize" || fn == "#arraysearch" || fn == "#arraydiff" ||
                        fn == "#arraymerge" || fn == "#arrayintersect" || fn == "#arrayunion" ||
                        fn == "#arrayunique" || fn == "#arraysort" || fn == "#arrayslice" || fn == "#arrayreset" ||
                        fn == "#set" || fn == "#subobject" || fn == "#param" || fn == "#rawparam" ||
                        fn == "#durage" || fn == "filepath"
                    if (!isKnown) return true
                    if (n.allArgs.any { containsOpaqueParserCall(it, depth + 1) }) return true
                }
                is WikitextAstNode.TemplateParamRef -> {
                    if (n.defaultNodes != null && containsOpaqueParserCall(n.defaultNodes, depth + 1)) return true
                }
                else -> Unit
            }
        }
        return false
    }

    private fun splitTopLevelDoubleColon(
        nodes: List<WikitextAstNode>
    ): Pair<List<WikitextAstNode>, List<WikitextAstNode>>? {
        for (idx in nodes.indices) {
            val n = nodes[idx]
            if (n is WikitextAstNode.Text) {
                val sep = n.content.indexOf("::")
                if (sep >= 0) {
                    val left = ArrayList<WikitextAstNode>(idx + 1)
                    for (j in 0 until idx) left.add(nodes[j])
                    if (sep > 0) {
                        left.add(WikitextAstNode.Text(n.content.substring(0, sep), n.startOffset, n.startOffset + sep))
                    }
                    val right = ArrayList<WikitextAstNode>(nodes.size - idx)
                    if (sep + 2 < n.content.length) {
                        right.add(WikitextAstNode.Text(n.content.substring(sep + 2), n.startOffset + sep + 2, n.endOffset))
                    }
                    for (j in (idx + 1) until nodes.size) right.add(nodes[j])
                    return left to right
                }
            }
        }
        return null
    }

    private fun extractLeadingTextPrefix(nodes: List<WikitextAstNode>): String {
        val sb = StringBuilder()
        for (n in nodes) {
            when (n) {
                is WikitextAstNode.Comment -> continue
                is WikitextAstNode.Text -> {
                    sb.append(n.content)
                    if (sb.length >= 24) break
                }
                else -> break
            }
        }
        return sb.toString()
    }

    private fun stripLeadingNamespaceFromNodes(nodes: List<WikitextAstNode>): List<WikitextAstNode> {
        var skippedLeadingColon = false
        for (idx in nodes.indices) {
            val n = nodes[idx]
            if (n is WikitextAstNode.Comment) continue
            if (n !is WikitextAstNode.Text) return nodes.subList(idx, nodes.size)
            var scan = 0
            while (scan < n.content.length && n.content[scan].isWhitespace()) scan++
            if (!skippedLeadingColon && scan < n.content.length && n.content[scan] == ':') {
                skippedLeadingColon = true
                scan++
            }
            val colonIdx = n.content.indexOf(':', scan)
            if (colonIdx >= 0) {
                val out = ArrayList<WikitextAstNode>(nodes.size - idx)
                if (colonIdx + 1 < n.content.length) {
                    out.add(
                        WikitextAstNode.Text(
                            content = n.content.substring(colonIdx + 1),
                            startOffset = n.startOffset + colonIdx + 1,
                            endOffset = n.endOffset
                        )
                    )
                }
                for (j in (idx + 1) until nodes.size) out.add(nodes[j])
                return out
            }
        }
        return nodes
    }

    private fun containsParamRef(nodes: List<WikitextAstNode>): Boolean {
        for (n in nodes) {
            when (n) {
                is WikitextAstNode.TemplateParamRef -> return true
                is WikitextAstNode.TemplateCall -> {
                    if (containsParamRef(n.targetNodes)) return true
                    if (n.arguments.entries.any { containsParamRef(it.rawNodes) }) return true
                }
                is WikitextAstNode.ParserFunctionCall -> {
                    if (n.allArgs.any { containsParamRef(it) }) return true
                }
                else -> Unit
            }
        }
        return false
    }

    private fun looksLikeMissingParamErrorAst(nodes: List<WikitextAstNode>): Boolean {
        for (n in nodes) {
            when (n) {
                is WikitextAstNode.HtmlTag -> {
                    if (n.attributesRaw.contains("class=\"error\"", ignoreCase = true) ||
                        n.attributesRaw.contains("class='error'", ignoreCase = true)
                    ) return true
                }
                is WikitextAstNode.Text -> {
                    if (n.content.contains("缺少") ||
                        n.content.contains("必填") ||
                        n.content.contains("必须填写")
                    ) return true
                }
                else -> Unit
            }
        }
        return false
    }

    private fun renderRawSliceHint(nodes: List<WikitextAstNode>): String = buildString {
        fun appendNodes(list: List<WikitextAstNode>, depth: Int) {
            if (depth > 4) return
            for (n in list) {
                when (n) {
                    is WikitextAstNode.Text -> append(n.content)
                    is WikitextAstNode.TemplateParamRef -> {
                        append("{{{")
                        appendNodes(n.nameNodes, depth + 1)
                        if (n.hasPipe) {
                            append('|')
                            appendNodes(n.defaultNodes.orEmpty(), depth + 1)
                        }
                        append("}}}")
                    }
                    is WikitextAstNode.TemplateCall -> {
                        append("{{")
                        appendNodes(n.targetNodes, depth + 1)
                        append("}}")
                    }
                    is WikitextAstNode.ParserFunctionCall -> {
                        append("{{")
                        append(n.rawFunctionName)
                        append(':')
                        appendNodes(n.firstArgNodes, depth + 1)
                        append("}}")
                    }
                    else -> Unit
                }
            }
        }
        appendNodes(nodes, 0)
    }.trim()

    private fun isValidSwitchEnumKey(key: String): Boolean {
        if (key.isEmpty() || key.length > 48) return false
        if (key.equals("#default", ignoreCase = true)) return false
        if (key.contains("{{") || key.contains("}}") || key.contains('\n')) return false
        return true
    }

    private fun normalizeDelimiter(raw: String): String {
        val noNewline = raw.trim('\r', '\n')
        return when (noNewline.trim()) {
            "\\n" -> "\n"
            "" -> ""
            else -> if (noNewline.any { !it.isWhitespace() }) {
                val trimmed = noNewline.trim()
                if (noNewline.startsWith(trimmed) && noNewline.length == trimmed.length + 1 && noNewline.endsWith(" ")) {
                    noNewline
                } else {
                    trimmed
                }
            } else {
                ""
            }
        }
    }

    private fun startsWithFilePrefix(head: String): Boolean {
        val h = head.trim().trimStart(':')
        return h.startsWith("文件:") ||
            h.startsWith("File:", ignoreCase = true) ||
            h.startsWith("Image:", ignoreCase = true) ||
            h.startsWith("图像:")
    }

    private fun startsWithCategoryPrefix(head: String): Boolean {
        val h = head.trim().trimStart(':')
        return h.startsWith("分类:") || h.startsWith("Category:", ignoreCase = true)
    }

    private fun confidenceRank(conf: TemplateInferenceConfidence): Int = when (conf) {
        TemplateInferenceConfidence.CONFIRMED -> 3
        TemplateInferenceConfidence.INFERRED -> 2
        TemplateInferenceConfidence.UNKNOWN -> 1
    }

    private fun minConfidence(
        a: TemplateInferenceConfidence,
        b: TemplateInferenceConfidence
    ): TemplateInferenceConfidence = if (confidenceRank(a) <= confidenceRank(b)) a else b
}
