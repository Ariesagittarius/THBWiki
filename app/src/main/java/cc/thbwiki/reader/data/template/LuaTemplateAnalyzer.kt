package cc.thbwiki.reader.data.template

/**
 * Pure Kotlin static analyzer for Scribunto Lua modules referenced by THBWiki templates (`#invoke:`).
 *
 * Extracts:
 * - Direct argument access: `frame.args['x']`, `frame.args["x"]`, `frame.args.x`, `args['x']`,
 *   `args["x"]`, `args.x`, `frame:getParent().args[...]`, and local aliases assigned from them.
 * - THBWiki's `libargs.namedDict(frame.args, { 'a', 'b', ... })` key lists (and nested aliases).
 * - Cross-boundary page variables via `mw.ext.VariablesLua` and aliases (`varLua.var`, `vardefine`, etc.).
 * - Static lookup tables (e.g., `diff_dict = { ['ENHL'] = ..., ... }`) mapped back to parameters.
 * - Dynamic concatenated keys (e.g., `args['前缀' .. i]`) flagged as dynamic keys.
 */
internal object LuaTemplateAnalyzer {

    data class LuaParamFinding(
        val name: String,
        val aliases: MutableSet<String> = linkedSetOf(),
        var isPositional: Boolean = false,
        var isDynamicKey: Boolean = false,
        var dynamicPattern: String? = null,
        var defaultValue: String? = null,
        val enumValues: MutableSet<String> = linkedSetOf(),
        val relatedVariables: MutableSet<String> = linkedSetOf()
    )

    data class LuaVarCount(
        var reads: Int = 0,
        var writes: Int = 0
    )

    data class LuaAnalysisResult(
        val params: LinkedHashMap<String, LuaParamFinding> = linkedMapOf(),
        val variables: LinkedHashMap<String, LuaVarCount> = linkedMapOf(),
        val staticTables: List<LuaStaticTableHint> = emptyList()
    )

    private val RESERVED_LUA_DOT_KEYS = setOf(
        "args", "getParent", "getTitle", "expandTemplate", "preprocess", "callParserFunction",
        "extensionTag", "newChild", "argumentPairs", "insert", "remove", "concat", "sort", "unpack"
    )

    private val POSITIONAL_INDEX_REGEX = Regex("""^[1-9]\d*$""")
    private val IDENT_KEY_REGEX = Regex("""^[A-Za-z_\u4E00-\u9FFF][A-Za-z0-9_\u4E00-\u9FFF]*$""")

    fun analyze(moduleName: String, rawLua: String): LuaAnalysisResult {
        if (rawLua.isBlank()) return LuaAnalysisResult()
        val code = stripLuaComments(rawLua)

        val params = linkedMapOf<String, LuaParamFinding>()
        val variables = linkedMapOf<String, LuaVarCount>()

        fun touchParam(rawName: String, isDynamic: Boolean = false, pattern: String? = null): LuaParamFinding? {
            val clean = rawName.trim()
            if (clean.isEmpty()) return null
            val existing = params[clean]
            if (existing != null) {
                if (isDynamic) existing.isDynamicKey = true
                if (!pattern.isNullOrBlank() && existing.dynamicPattern == null) existing.dynamicPattern = pattern
                return existing
            }
            val created = LuaParamFinding(
                name = clean,
                isPositional = !isDynamic && POSITIONAL_INDEX_REGEX.matches(clean),
                isDynamicKey = isDynamic,
                dynamicPattern = pattern
            )
            params[clean] = created
            return created
        }

        // 1. Track local aliases of frame:getParent(), frame.args, getArgs(frame), libargs.namedDict(...)
        val parentFrameAliases = linkedSetOf<String>()
        val argTableAliases = linkedSetOf("args")

        val parentAliasRegex = Regex(
            """\b(?:local\s+)?([A-Za-z_][A-Za-z0-9_]*)\s*=\s*[A-Za-z_][A-Za-z0-9_]*\s*:\s*getParent\s*\(\s*\)"""
        )
        parentAliasRegex.findAll(code).forEach { m ->
            parentFrameAliases += m.groupValues[1]
        }

        val argAliasRegex = Regex(
            """\b(?:local\s+)?([A-Za-z_][A-Za-z0-9_]*)\s*=\s*(?:[A-Za-z_][A-Za-z0-9_]*(?:\s*:\s*getParent\s*\(\s*\))?\s*\.\s*args\b|(?:[A-Za-z_][A-Za-z0-9_]*\s*\.\s*)?(?:getArgs|namedDict|namedList|normalize_args|ArgsTracker)\s*\()"""
        )
        argAliasRegex.findAll(code).forEach { m ->
            val alias = m.groupValues[1]
            if (alias != "frame") argTableAliases += alias
        }

        // 2. Scan THBWiki `libargs.namedDict(frame.args, { 'a', 'b', ... })` and `namedDict(...)`
        scanNamedDictCalls(code, argTableAliases) { key, keyAliases ->
            val finding = touchParam(key)
            if (finding != null && keyAliases.isNotEmpty()) {
                finding.aliases.addAll(keyAliases)
            }
        }

        // Build unified arg table base expression regex
        val baseTargets = linkedSetOf<String>()
        baseTargets += """[A-Za-z_][A-Za-z0-9_]*\s*:\s*getParent\s*\(\s*\)\s*\.\s*args"""
        baseTargets += """frame\s*\.\s*args"""
        for (pAlias in parentFrameAliases) {
            baseTargets += """${Regex.escape(pAlias)}\s*\.\s*args"""
        }
        for (aAlias in argTableAliases) {
            baseTargets += Regex.escape(aAlias)
        }
        val basePattern = "(?:${baseTargets.joinToString("|")})"

        // 3. Direct quoted bracket keys: args['x'], frame.args["x"], frame:getParent().args['x']
        val quotedBracketRegex = Regex("""(?<![A-Za-z0-9_.])$basePattern\s*\[\s*(['"])([^'"\r\n]+)\1\s*]""")
        quotedBracketRegex.findAll(code).forEach { m ->
            touchParam(m.groupValues[2])
        }

        // 4. Direct numeric positional keys: args[1], frame.args[2]
        val numericBracketRegex = Regex("""(?<![A-Za-z0-9_.])$basePattern\s*\[\s*([1-9]\d*)\s*]""")
        numericBracketRegex.findAll(code).forEach { m ->
            touchParam(m.groupValues[1])
        }

        // 5. Direct dot access: frame.args.x, args.x (exclude method calls `args.foo(`)
        val dotKeyRegex = Regex("""(?<![A-Za-z0-9_.])$basePattern\s*\.\s*([A-Za-z_\u4E00-\u9FFF][A-Za-z0-9_\u4E00-\u9FFF]*)(?!\s*[\(:])""")
        dotKeyRegex.findAll(code).forEach { m ->
            val key = m.groupValues[1]
            if (key !in RESERVED_LUA_DOT_KEYS) {
                touchParam(key)
            }
        }

        // 6. Dynamic concatenated keys: args['前缀' .. i], frame.args["说明" .. idx], args[string.format(...)]
        val dynamicBracketRegex = Regex("""(?<![A-Za-z0-9_.])$basePattern\s*\[\s*([^\[\]\r\n]*\.\.[^\[\]\r\n]*)\s*]""")
        dynamicBracketRegex.findAll(code).forEach { m ->
            val expr = m.groupValues[1].trim()
            val dynamicLabel = formatDynamicLuaKey(expr)
            if (dynamicLabel != null) {
                touchParam(
                    rawName = dynamicLabel,
                    isDynamic = true,
                    pattern = expr
                )
            }
        }
        val formatKeyRegex = Regex(
            """(?<![A-Za-z0-9_.])$basePattern\s*\[\s*(?:string\s*\.\s*format\s*\(\s*(['"])([^'"\r\n]+)\1|\(\s*(['"])([^'"\r\n]+)\3\s*\)\s*:\s*format\s*\()"""
        )
        formatKeyRegex.findAll(code).forEach { m ->
            val fmt = m.groupValues[2].ifEmpty { m.groupValues[4] }
            val dynamicLabel = fmt.replace(Regex("""%[-+0-9.]*[diouxXeEfFgGcqs]"""), "*").trim()
            if (dynamicLabel.isNotEmpty() && dynamicLabel != "*" && dynamicLabel.contains('*')) {
                touchParam(
                    rawName = dynamicLabel,
                    isDynamic = true,
                    pattern = fmt
                )
            }
        }

        // 6b. THBWiki `callParserFunction('#rawparam'|'#param', ...)`, `ArgsTracker:mark_used(...)`, and `ipairs{...}` loops
        val rawParamCallRegex = Regex(
            """\b[A-Za-z_][A-Za-z0-9_]*\s*:\s*callParserFunction\s*\(\s*(['"])#(rawparam|param)\1\s*,\s*([^)\r\n]+)\)"""
        )
        rawParamCallRegex.findAll(code).forEach { m ->
            val fn = m.groupValues[2]
            val argTail = m.groupValues[3]
            extractFlatQuotedStrings(argTail).forEachIndexed { idx, key ->
                if (!(fn == "param" && idx == 0 && (key == "&" || key == "$"))) {
                    touchParam(key)
                }
            }
        }
        val markUsedRegex = Regex("""(?<![A-Za-z0-9_.])$basePattern\s*:\s*mark_used\s*\(\s*([^)\r\n]+)\)""")
        markUsedRegex.findAll(code).forEach { m ->
            extractFlatQuotedStrings(m.groupValues[1]).forEach { key ->
                touchParam(key)
            }
        }
        val ipairsKeyLoopRegex = Regex(
            """\bfor\s+(?:[A-Za-z_][A-Za-z0-9_]*\s*,\s*)?([A-Za-z_][A-Za-z0-9_]*)\s+in\s+(?:i?pairs)\s*\(?\s*\{([^}\r\n]+)\}\s*\)?\s+do\b"""
        )
        ipairsKeyLoopRegex.findAll(code).forEach { m ->
            val loopVar = m.groupValues[1]
            val tableBody = m.groupValues[2]
            val tailWindow = code.substring(m.range.last, (m.range.last + 320).coerceAtMost(code.length))
            val usesLoopVarAsArg = Regex("""$basePattern\s*\[\s*${Regex.escape(loopVar)}\s*]""").containsMatchIn(tailWindow) ||
                Regex("""callParserFunction\s*\(\s*['"]#(?:raw)?param['"]\s*,\s*${Regex.escape(loopVar)}\b""").containsMatchIn(tailWindow)
            if (usesLoopVarAsArg) {
                extractFlatQuotedStrings(tableBody).forEach { key -> touchParam(key) }
            }
        }

        // 7. Track local variables assigned from args (for enum lookup & default value inference)
        val localVarToParam = linkedMapOf<String, String>()
        val varAssignBracketRegex = Regex(
            """\b(?:local\s+)?([A-Za-z_][A-Za-z0-9_]*)\s*=\s*(?:[A-Za-z0-9_.]+\s*\(\s*)?$basePattern\s*\[\s*(['"])([^'"\r\n]+)\2\s*]\s*\)?(?:\s+or\s+(['"])([^'"\r\n]*)\4)?"""
        )
        varAssignBracketRegex.findAll(code).forEach { m ->
            val varName = m.groupValues[1]
            val paramName = m.groupValues[3].trim()
            val defaultLit = m.groupValues[5]
            if (paramName.isNotEmpty()) {
                localVarToParam[varName] = paramName
                val p = touchParam(paramName)
                if (p != null && defaultLit.isNotEmpty() && p.defaultValue == null) {
                    p.defaultValue = defaultLit
                }
            }
        }

        val varAssignDotRegex = Regex(
            """\b(?:local\s+)?([A-Za-z_][A-Za-z0-9_]*)\s*=\s*(?:[A-Za-z0-9_.]+\s*\(\s*)?$basePattern\s*\.\s*([A-Za-z_\u4E00-\u9FFF][A-Za-z0-9_\u4E00-\u9FFF]*)\s*\)?(?:\s+or\s+(['"])([^'"\r\n]*)\3)?"""
        )
        varAssignDotRegex.findAll(code).forEach { m ->
            val varName = m.groupValues[1]
            val paramName = m.groupValues[2].trim()
            val defaultLit = m.groupValues[4]
            if (paramName.isNotEmpty() && paramName !in RESERVED_LUA_DOT_KEYS) {
                localVarToParam[varName] = paramName
                val p = touchParam(paramName)
                if (p != null && defaultLit.isNotEmpty() && p.defaultValue == null) {
                    p.defaultValue = defaultLit
                }
            }
        }

        // Also infer default from direct `args['k'] or 'default'` and chained `args.k or args['alias'] or 'default'`
        val inlineOrDefaultRegex = Regex(
            """(?<![A-Za-z0-9_.])$basePattern\s*\[\s*(['"])([^'"\r\n]+)\1\s*]\s+or\s+(['"])([^'"\r\n]+)\3"""
        )
        inlineOrDefaultRegex.findAll(code).forEach { m ->
            val paramName = m.groupValues[2].trim()
            val defaultLit = m.groupValues[4]
            val p = params[paramName]
            if (p != null && p.defaultValue == null) {
                p.defaultValue = defaultLit
            }
        }

        val chainedOrRegex = Regex(
            """\b(?:local\s+)?[A-Za-z_][A-Za-z0-9_]*\s*=\s*($basePattern(?:\s*\[\s*['"][^'"\r\n]+['"]\s*]|\s*\.\s*[A-Za-z_\u4E00-\u9FFF][A-Za-z0-9_\u4E00-\u9FFF]*))(?:\s+or\s+$basePattern(?:\s*\[\s*['"][^'"\r\n]+['"]\s*]|\s*\.\s*[A-Za-z_\u4E00-\u9FFF][A-Za-z0-9_\u4E00-\u9FFF]*))+\s+or\s+(['"])([^'"\r\n]+)\2"""
        )
        chainedOrRegex.findAll(code).forEach { m ->
            val firstExpr = m.groupValues[1]
            val defaultLit = m.groupValues[3]
            val firstBracket = quotedBracketRegex.find(firstExpr)?.groupValues?.get(2)?.trim()
            val firstDot = dotKeyRegex.find(firstExpr)?.groupValues?.get(1)?.trim()
                ?.takeIf { it !in RESERVED_LUA_DOT_KEYS }
            val primaryKey = firstBracket ?: firstDot
            if (!primaryKey.isNullOrEmpty() && defaultLit.isNotEmpty()) {
                val p = params[primaryKey]
                if (p != null && p.defaultValue == null) {
                    p.defaultValue = defaultLit
                }
            }
        }

        // 8. Scan VariablesLua cross-boundary page variable reads & writes
        val varLuaAliases = linkedSetOf("mw.ext.VariablesLua", "varLua", "variablesLua", "varsLua")
        val varLuaAliasRegex = Regex(
            """\b(?:local\s+)?([A-Za-z_][A-Za-z0-9_]*)\s*=\s*mw\s*\.\s*ext\s*\.\s*VariablesLua\b"""
        )
        varLuaAliasRegex.findAll(code).forEach { m ->
            varLuaAliases += m.groupValues[1]
        }
        val varLuaTargetPattern = varLuaAliases.joinToString("|") { alias ->
            alias.split('.').joinToString("""\s*\.\s*""") { Regex.escape(it) }
        }
        val varLuaCallRegex = Regex(
            """\b(?:$varLuaTargetPattern)\s*[.:]\s*(var|var_final|varexists|vardefine|vardefineecho)\s*\(\s*(['"])([^'"\r\n]+)\2([^)\r\n]*)\)"""
        )
        varLuaCallRegex.findAll(code).forEach { m ->
            val fn = m.groupValues[1]
            val varName = m.groupValues[3].trim()
            val tailArgs = m.groupValues[4]
            if (varName.isNotEmpty()) {
                val counter = variables.getOrPut(varName) { LuaVarCount() }
                if (fn == "vardefine" || fn == "vardefineecho") {
                    counter.writes++
                    // Link any param passed as the value into vardefine
                    quotedBracketRegex.findAll(tailArgs).forEach { pm ->
                        params[pm.groupValues[2].trim()]?.relatedVariables?.add(varName)
                    }
                    dotKeyRegex.findAll(tailArgs).forEach { pm ->
                        params[pm.groupValues[1].trim()]?.relatedVariables?.add(varName)
                    }
                    localVarToParam.forEach { (lv, pName) ->
                        if (Regex("""\b${Regex.escape(lv)}\b""").containsMatchIn(tailArgs)) {
                            params[pName]?.relatedVariables?.add(varName)
                        }
                    }
                } else {
                    counter.reads++
                }
            }
        }

        // Also detect `local x = args['foo'] or varLua.var('bar')` linking param 'foo' to page var 'bar'
        val paramFallbackVarRegex = Regex(
            """(?<![A-Za-z0-9_.])$basePattern\s*\[\s*(['"])([^'"\r\n]+)\1\s*]\s+or\s+(?:$varLuaTargetPattern)\s*[.:]\s*(?:var|var_final)\s*\(\s*(['"])([^'"\r\n]+)\3"""
        )
        paramFallbackVarRegex.findAll(code).forEach { m ->
            val pName = m.groupValues[2].trim()
            val vName = m.groupValues[4].trim()
            if (pName.isNotEmpty() && vName.isNotEmpty()) {
                touchParam(pName)?.relatedVariables?.add(vName)
            }
        }

        // 9. Static lookup tables -> enum hints (e.g. `diff_dict = { ['ENHL'] = ..., ['E'] = ... }`)
        val staticTables = extractStaticLookupTables(
            moduleName = moduleName,
            code = code,
            basePattern = basePattern,
            localVarToParam = localVarToParam,
            params = params
        )

        // 10. Merge AST-backed static analysis (LuaModuleAnalyzer) for higher-precision param defaults,
        //     aliases, enums, VariablesLua dependencies, and explicit dynamic boundaries.
        val astReport = runCatching {
            cc.thbwiki.reader.data.lua.analysis.LuaModuleAnalyzer.analyze(moduleName, rawLua)
        }.getOrNull()
        if (astReport != null) {
            for (ap in astReport.deterministicParams) {
                val finding = touchParam(ap.name)
                if (finding != null) {
                    finding.aliases.addAll(ap.aliases)
                    if (finding.defaultValue == null && !ap.defaultValue.isNullOrBlank()) {
                        finding.defaultValue = ap.defaultValue
                    }
                    finding.enumValues.addAll(ap.enumValues)
                }
            }
            for (dyn in astReport.dynamicBoundaries) {
                touchParam(
                    rawName = dyn.expression,
                    isDynamic = true,
                    pattern = dyn.reason
                )
            }
            for (dep in astReport.dependencies) {
                when (dep.kind) {
                    cc.thbwiki.reader.data.lua.analysis.LuaDependencyKind.PAGE_VARIABLE_READ -> {
                        variables.getOrPut(dep.target) { LuaVarCount() }.reads++
                    }
                    cc.thbwiki.reader.data.lua.analysis.LuaDependencyKind.PAGE_VARIABLE_WRITE -> {
                        variables.getOrPut(dep.target) { LuaVarCount() }.writes++
                    }
                    else -> Unit
                }
            }
        }

        return LuaAnalysisResult(
            params = params,
            variables = variables,
            staticTables = staticTables
        )
    }

    private fun scanNamedDictCalls(
        code: String,
        argTableAliases: MutableSet<String>,
        onKey: (key: String, aliases: List<String>) -> Unit
    ) {
        val callRegex = Regex("""\b(?:(?:local\s+)?([A-Za-z_][A-Za-z0-9_]*)\s*=\s*)?(?:[A-Za-z_][A-Za-z0-9_]*\s*\.\s*)?(?:namedDict|namedList)\s*\(""")
        callRegex.findAll(code).forEach { m ->
            val assignedVar = m.groupValues[1]
            if (assignedVar.isNotBlank() && assignedVar != "frame") {
                argTableAliases += assignedVar
            }
            val openParenIdx = m.range.last
            val closeParenIdx = findMatchingDelimiter(code, openParenIdx, '(', ')') ?: return@forEach
            val inner = code.substring(openParenIdx + 1, closeParenIdx)
            val braceStart = inner.indexOf('{')
            if (braceStart < 0) return@forEach
            val braceEnd = findMatchingDelimiter(inner, braceStart, '{', '}') ?: return@forEach
            val tableBody = inner.substring(braceStart + 1, braceEnd)
            parseNamedDictTableEntries(tableBody, onKey)
        }
    }

    private fun parseNamedDictTableEntries(
        tableBody: String,
        onKey: (key: String, aliases: List<String>) -> Unit
    ) {
        val entries = splitTopLevelLua(tableBody, ',')
        val quotedStrRegex = Regex("""^(['"])([^'"\r\n]+)\1$""")
        val bracketKeyAssignRegex = Regex("""^\[\s*(['"])([^'"\r\n]+)\1\s*]\s*=\s*(.+)$""", RegexOption.DOT_MATCHES_ALL)
        val identAssignRegex = Regex("""^([A-Za-z_][A-Za-z0-9_]*)\s*=\s*(['"])([^'"\r\n]+)\2$""")

        for (rawEntry in entries) {
            val entry = rawEntry.trim()
            if (entry.isEmpty()) continue
            val simpleMatch = quotedStrRegex.matchEntire(entry)
            if (simpleMatch != null) {
                onKey(simpleMatch.groupValues[2], emptyList())
                continue
            }
            val bracketMatch = bracketKeyAssignRegex.matchEntire(entry)
            if (bracketMatch != null) {
                val primary = bracketMatch.groupValues[2]
                val rhs = bracketMatch.groupValues[3].trim()
                val nestedAliases = if (rhs.startsWith("{") && rhs.endsWith("}")) {
                    extractFlatQuotedStrings(rhs.substring(1, rhs.length - 1))
                } else {
                    emptyList()
                }
                onKey(primary, nestedAliases.filter { it != primary })
                continue
            }
            val identMatch = identAssignRegex.matchEntire(entry)
            if (identMatch != null) {
                onKey(identMatch.groupValues[3], emptyList())
                continue
            }
            if (entry.startsWith("{") && entry.endsWith("}")) {
                val group = extractFlatQuotedStrings(entry.substring(1, entry.length - 1))
                if (group.isNotEmpty()) {
                    onKey(group.first(), group.drop(1))
                }
            }
        }
    }

    private fun extractFlatQuotedStrings(body: String): List<String> {
        val strRegex = Regex("""(['"])([^'"\r\n]+)\1""")
        return strRegex.findAll(body).map { it.groupValues[2].trim() }.filter { it.isNotEmpty() }.toList()
    }

    private fun extractStaticLookupTables(
        moduleName: String,
        code: String,
        basePattern: String,
        localVarToParam: Map<String, String>,
        params: LinkedHashMap<String, LuaParamFinding>
    ): List<LuaStaticTableHint> {
        val results = mutableListOf<LuaStaticTableHint>()
        val tableDefRegex = Regex("""\b(?:local\s+)?([A-Za-z_][A-Za-z0-9_]*)\s*=\s*\{""")
        val bracketKeyRegex = Regex("""^\[\s*(['"])([^'"\r\n]+)\1\s*]\s*=\s*(.+)$""", RegexOption.DOT_MATCHES_ALL)
        val identKeyRegex = Regex("""^([A-Za-z_\u4E00-\u9FFF][A-Za-z0-9_\u4E00-\u9FFF]*)\s*=\s*(.+)$""", RegexOption.DOT_MATCHES_ALL)

        tableDefRegex.findAll(code).forEach { m ->
            val tableName = m.groupValues[1]
            if (tableName == "p" || tableName == "M" || tableName == "export") return@forEach
            val openBrace = m.range.last
            val closeBrace = findMatchingDelimiter(code, openBrace, '{', '}') ?: return@forEach
            val body = code.substring(openBrace + 1, closeBrace)
            if (body.contains("function(") || body.contains("function (")) return@forEach

            val entries = splitTopLevelLua(body, ',')
            val keys = linkedSetOf<String>()
            var keyedEntryCount = 0
            for (raw in entries) {
                val entry = raw.trim()
                if (entry.isEmpty()) continue
                val bm = bracketKeyRegex.matchEntire(entry)
                if (bm != null) {
                    val k = bm.groupValues[2].trim()
                    if (k.isNotEmpty() && k.length <= 40) {
                        keys += k
                        keyedEntryCount++
                    }
                    continue
                }
                val im = identKeyRegex.matchEntire(entry)
                if (im != null) {
                    val k = im.groupValues[1].trim()
                    if (k.isNotEmpty() && k.length <= 40 && IDENT_KEY_REGEX.matches(k)) {
                        keys += k
                        keyedEntryCount++
                    }
                }
            }
            if (keyedEntryCount < 2 || keys.size !in 2..40) return@forEach

            // Try to bind this static table to a parameter where `tableName[...]` is indexed
            var boundParam: String? = null
            val escapedName = Regex.escape(tableName)
            val directArgLookup = Regex("""\b$escapedName\s*\[\s*(?:[A-Za-z0-9_.]+\s*\(\s*)?$basePattern\s*\[\s*(['"])([^'"\r\n]+)\1\s*]""")
            directArgLookup.find(code)?.let { lm ->
                boundParam = lm.groupValues[2].trim()
            }
            if (boundParam == null) {
                val directDotLookup = Regex("""\b$escapedName\s*\[\s*(?:[A-Za-z0-9_.]+\s*\(\s*)?$basePattern\s*\.\s*([A-Za-z_\u4E00-\u9FFF][A-Za-z0-9_\u4E00-\u9FFF]*)""")
                directDotLookup.find(code)?.let { lm ->
                    val k = lm.groupValues[1].trim()
                    if (k !in RESERVED_LUA_DOT_KEYS) boundParam = k
                }
            }
            if (boundParam == null) {
                val varLookup = Regex("""\b$escapedName\s*\[\s*(?:[A-Za-z0-9_.]+\s*\(\s*)?([A-Za-z_][A-Za-z0-9_]*)\s*\)?\s*]""")
                for (vm in varLookup.findAll(code)) {
                    val v = vm.groupValues[1]
                    val mapped = localVarToParam[v]
                    if (mapped != null) {
                        boundParam = mapped
                        break
                    }
                }
            }

            if (boundParam != null) {
                params[boundParam]?.enumValues?.addAll(keys)
            }
            results += LuaStaticTableHint(
                moduleName = moduleName,
                tableName = tableName,
                keys = keys.toList(),
                boundParam = boundParam
            )
        }
        return results
    }

    private fun formatDynamicLuaKey(expr: String): String? {
        val parts = expr.split("..").map { it.trim() }.filter { it.isNotEmpty() }
        if (parts.size < 2) return null
        val strLit = Regex("""^(['"])([^'"\r\n]+)\1$""")
        val rendered = buildString {
            var hasStaticText = false
            for (part in parts) {
                val m = strLit.matchEntire(part)
                if (m != null) {
                    append(m.groupValues[2])
                    hasStaticText = true
                } else {
                    if (isEmpty() || last() != '*') append('*')
                }
            }
            if (!hasStaticText) return null
        }
        return rendered.takeIf { it.isNotBlank() && it != "*" }
    }

    /**
     * Strips Lua single-line (`--...`) and long-bracket (`--[[...]]`, `--[=[...]=]`) comments
     * while faithfully preserving string literals and newlines.
     */
    internal fun stripLuaComments(src: String): String {
        val out = StringBuilder(src.length)
        var i = 0
        val n = src.length
        while (i < n) {
            val c = src[i]
            // String literal: '...' or "..."
            if (c == '\'' || c == '"') {
                val quote = c
                out.append(c)
                i++
                while (i < n) {
                    val sc = src[i]
                    out.append(sc)
                    if (sc == '\\' && i + 1 < n) {
                        i++
                        out.append(src[i])
                    } else if (sc == quote) {
                        i++
                        break
                    }
                    i++
                }
                continue
            }
            // Long bracket string: [=*[ ... ]=*]
            if (c == '[') {
                val eqCount = matchLongBracketOpen(src, i)
                if (eqCount >= 0) {
                    val closeToken = "]" + "=".repeat(eqCount) + "]"
                    val endIdx = src.indexOf(closeToken, i + 2 + eqCount)
                    val stop = if (endIdx >= 0) endIdx + closeToken.length else n
                    out.append(src, i, stop)
                    i = stop
                    continue
                }
            }
            // Comment: -- or --[=*[
            if (c == '-' && i + 1 < n && src[i + 1] == '-') {
                val eqCount = if (i + 2 < n && src[i + 2] == '[') {
                    matchLongBracketOpen(src, i + 2)
                } else {
                    -1
                }
                if (eqCount >= 0) {
                    val closeToken = "]" + "=".repeat(eqCount) + "]"
                    val endIdx = src.indexOf(closeToken, i + 4 + eqCount)
                    val stop = if (endIdx >= 0) endIdx + closeToken.length else n
                    for (k in i until stop) {
                        out.append(if (src[k] == '\n') '\n' else ' ')
                    }
                    i = stop
                } else {
                    val nl = src.indexOf('\n', i + 2)
                    val stop = if (nl >= 0) nl else n
                    for (k in i until stop) out.append(' ')
                    i = stop
                }
                continue
            }
            out.append(c)
            i++
        }
        return out.toString()
    }

    private fun matchLongBracketOpen(src: String, start: Int): Int {
        if (start >= src.length || src[start] != '[') return -1
        var j = start + 1
        while (j < src.length && src[j] == '=') j++
        return if (j < src.length && src[j] == '[') j - start - 1 else -1
    }

    private fun findMatchingDelimiter(src: String, openIdx: Int, openChar: Char, closeChar: Char): Int? {
        var depth = 0
        var i = openIdx
        val n = src.length
        while (i < n) {
            val c = src[i]
            if (c == '\'' || c == '"') {
                val quote = c
                i++
                while (i < n) {
                    if (src[i] == '\\' && i + 1 < n) {
                        i += 2
                        continue
                    }
                    if (src[i] == quote) {
                        i++
                        break
                    }
                    i++
                }
                continue
            }
            if (c == openChar) {
                depth++
            } else if (c == closeChar) {
                depth--
                if (depth == 0) return i
            }
            i++
        }
        return null
    }

    private fun splitTopLevelLua(src: String, separator: Char): List<String> {
        val result = mutableListOf<String>()
        var paren = 0
        var brace = 0
        var bracket = 0
        var start = 0
        var i = 0
        val n = src.length
        while (i < n) {
            val c = src[i]
            if (c == '\'' || c == '"') {
                val quote = c
                i++
                while (i < n) {
                    if (src[i] == '\\' && i + 1 < n) {
                        i += 2
                        continue
                    }
                    if (src[i] == quote) {
                        i++
                        break
                    }
                    i++
                }
                continue
            }
            when (c) {
                '(' -> paren++
                ')' -> if (paren > 0) paren--
                '{' -> brace++
                '}' -> if (brace > 0) brace--
                '[' -> bracket++
                ']' -> if (bracket > 0) bracket--
                separator -> if (paren == 0 && brace == 0 && bracket == 0) {
                    result += src.substring(start, i)
                    start = i + 1
                }
            }
            i++
        }
        if (start <= n) {
            result += src.substring(start, n)
        }
        return result
    }
}
