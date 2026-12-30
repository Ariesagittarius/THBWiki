package cc.thbwiki.reader.data.lua.analysis

import androidx.compose.runtime.Immutable
import cc.thbwiki.reader.data.lua.ast.LuaChunk
import cc.thbwiki.reader.data.lua.ast.LuaExpr
import cc.thbwiki.reader.data.lua.ast.LuaParser
import cc.thbwiki.reader.data.lua.ast.LuaSpan
import cc.thbwiki.reader.data.lua.ast.LuaStmt

@Immutable
data class LuaExportedFunction(
    val name: String,
    val params: List<String>,
    val hasVararg: Boolean,
    val acceptsFrame: Boolean,
    val line: Int,
    val startOffset: Int,
    val endOffset: Int
)

@Immutable
data class LuaParamBehavior(
    val name: String,
    val aliases: List<String> = emptyList(),
    val isPositional: Boolean = false,
    val defaultValue: String? = null,
    val enumValues: List<String> = emptyList(),
    val isConditionalGuard: Boolean = false,
    val firstLine: Int = 1
)

enum class LuaDependencyKind {
    REQUIRE_MODULE,
    LOAD_DATA_MODULE,
    EXPAND_TEMPLATE,
    PARSER_FUNCTION,
    SMW_QUERY,
    PAGE_VARIABLE_READ,
    PAGE_VARIABLE_WRITE
}

@Immutable
data class LuaCrossBoundaryDependency(
    val kind: LuaDependencyKind,
    val target: String,
    val line: Int,
    val startOffset: Int,
    val endOffset: Int
)

@Immutable
data class LuaDynamicBoundary(
    val expression: String,
    val reason: String,
    val line: Int,
    val startOffset: Int,
    val endOffset: Int
)

enum class LuaLintSeverity {
    ERROR,
    WARNING,
    INFO
}

@Immutable
data class LuaLintDiagnostic(
    val ruleId: String,
    val severity: LuaLintSeverity,
    val message: String,
    val detail: String = "",
    val line: Int,
    val startOffset: Int,
    val endOffset: Int
)

@Immutable
data class LuaFoldRange(
    val startLine: Int, // 0-based for Sora Editor
    val endLine: Int,
    val label: String
)

@Immutable
data class LuaStaticTableSummary(
    val tableName: String,
    val keys: List<String>,
    val line: Int
)

@Immutable
data class LuaModuleAnalysisReport(
    val moduleTitle: String,
    val exportedTableName: String? = null,
    val exportedFunctions: List<LuaExportedFunction> = emptyList(),
    val deterministicParams: List<LuaParamBehavior> = emptyList(),
    val dependencies: List<LuaCrossBoundaryDependency> = emptyList(),
    val dynamicBoundaries: List<LuaDynamicBoundary> = emptyList(),
    val staticTables: List<LuaStaticTableSummary> = emptyList(),
    val localSymbols: List<String> = emptyList(),
    val diagnostics: List<LuaLintDiagnostic> = emptyList(),
    val foldRanges: List<LuaFoldRange> = emptyList()
) {
    val hasDynamicLogic: Boolean get() = dynamicBoundaries.isNotEmpty()
    val errorCount: Int get() = diagnostics.count { it.severity == LuaLintSeverity.ERROR }
    val warningCount: Int get() = diagnostics.count { it.severity == LuaLintSeverity.WARNING }
}

/**
 * AST-backed static analyzer & Scribunto linter for THBWiki Lua 5.1 modules.
 *
 * Implements the 3-layer pragmatic analysis model:
 * 1. Deterministic AST & lexical scope propagation (exports, frame/args aliases, defaults, static lookup tables,
 *    require/loadData/expandTemplate/SMW/VariablesLua cross-boundary edges).
 * 2. Local Scribunto sandbox lint rules (syntax errors, implicit global writes, mw.log leftovers, expensive loop calls).
 * 3. Explicit uncertainty boundaries ([LuaDynamicBoundary]) whenever dynamic key concatenation, pairs(args),
 *    or metatable indirection prevents complete static enumeration.
 */
object LuaModuleAnalyzer {

    private val SCRIBUNTO_GLOBALS = setOf(
        "mw", "require", "pairs", "ipairs", "next", "select", "tonumber", "tostring", "type",
        "unpack", "pcall", "xpcall", "error", "assert", "setmetatable", "getmetatable",
        "rawget", "rawset", "rawequal", "string", "table", "math", "os", "bit32",
        "_G", "_VERSION", "arg"
    )

    private val RESERVED_ARGS_METHODS = setOf(
        "getParent", "getTitle", "expandTemplate", "preprocess", "callParserFunction",
        "extensionTag", "newChild", "argumentPairs", "insert", "remove", "concat", "sort", "unpack"
    )

    private val POSITIONAL_INDEX_REGEX = Regex("""^[1-9]\d*$""")

    fun analyze(moduleTitle: String, source: String): LuaModuleAnalysisReport {
        if (source.isBlank()) return LuaModuleAnalysisReport(moduleTitle = moduleTitle)
        val chunk = LuaParser.parse(source)
        return AnalyzerSession(moduleTitle, chunk).run()
    }

    private class MutableParamInfo(
        val name: String,
        val aliases: LinkedHashSet<String> = linkedSetOf(),
        val isPositional: Boolean = POSITIONAL_INDEX_REGEX.matches(name),
        var defaultValue: String? = null,
        val enumValues: LinkedHashSet<String> = linkedSetOf(),
        var isConditionalGuard: Boolean = false,
        val firstLine: Int
    )

    private class Scope(
        val parent: Scope? = null,
        val locals: MutableSet<String> = linkedSetOf(),
        val frameVars: MutableSet<String> = linkedSetOf(),
        val argsVars: MutableSet<String> = linkedSetOf(),
        val varLuaAliases: MutableSet<String> = linkedSetOf()
    ) {
        fun isLocal(name: String): Boolean =
            name in locals || (parent?.isLocal(name) == true)

        fun isFrameVar(name: String): Boolean =
            name in frameVars || (parent?.isFrameVar(name) == true)

        fun isArgsVar(name: String): Boolean =
            name in argsVars || (parent?.isArgsVar(name) == true)

        fun isVarLuaAlias(name: String): Boolean =
            name in varLuaAliases || (parent?.isVarLuaAlias(name) == true)
    }

    private class AnalyzerSession(
        private val moduleTitle: String,
        private val chunk: LuaChunk
    ) {
        private val diagnostics = ArrayList<LuaLintDiagnostic>()
        private val exportedFunctions = ArrayList<LuaExportedFunction>()
        private val params = LinkedHashMap<String, MutableParamInfo>()
        private val dependencies = ArrayList<LuaCrossBoundaryDependency>()
        private val dynamicBoundaries = ArrayList<LuaDynamicBoundary>()
        private val staticTables = LinkedHashMap<String, LuaStaticTableSummary>()
        private val foldRanges = ArrayList<LuaFoldRange>()
        private val topLevelLocals = LinkedHashSet<String>()

        private var exportedTableName: String? = null
        private var loopDepth = 0

        fun run(): LuaModuleAnalysisReport {
            // 1. Surface parser syntax errors directly
            for (err in chunk.errors) {
                diagnostics.add(
                    LuaLintDiagnostic(
                        ruleId = "lua-syntax",
                        severity = LuaLintSeverity.ERROR,
                        message = err.message,
                        detail = "第 ${err.line} 行第 ${err.column} 列存在 Lua 5.1 语法错误",
                        line = err.line,
                        startOffset = err.startOffset,
                        endOffset = err.endOffset
                    )
                )
            }

            // 2. Identify returned export table name (e.g. `return p`)
            val lastReturn = chunk.statements.lastOrNull { it is LuaStmt.ReturnStmt } as? LuaStmt.ReturnStmt
            val returnExpr = lastReturn?.values?.firstOrNull()
            when (returnExpr) {
                is LuaExpr.IdentExpr -> exportedTableName = returnExpr.name
                is LuaExpr.TableLit -> {
                    // Inline `return { main = function(frame) ... end }`
                    for (field in returnExpr.fields) {
                        val key = (field.key as? LuaExpr.StringLit)?.value ?: continue
                        val fn = field.value as? LuaExpr.FunctionExpr ?: continue
                        exportedFunctions.add(
                            LuaExportedFunction(
                                name = key,
                                params = fn.params,
                                hasVararg = fn.hasVararg,
                                acceptsFrame = fn.params.firstOrNull()?.contains("frame", ignoreCase = true) == true || fn.params.isNotEmpty(),
                                line = field.span.startLine,
                                startOffset = field.span.startOffset,
                                endOffset = field.span.endOffset
                            )
                        )
                    }
                }
                else -> Unit
            }

            // 3. Walk top-level statements with lexical scope
            val rootScope = Scope()
            rootScope.argsVars.add("args")
            rootScope.frameVars.add("frame")
            walkBlock(chunk.statements, rootScope, isTopLevel = true)

            return LuaModuleAnalysisReport(
                moduleTitle = moduleTitle,
                exportedTableName = exportedTableName,
                exportedFunctions = exportedFunctions.distinctBy { it.name to it.line },
                deterministicParams = params.values.map {
                    LuaParamBehavior(
                        name = it.name,
                        aliases = it.aliases.toList(),
                        isPositional = it.isPositional,
                        defaultValue = it.defaultValue,
                        enumValues = it.enumValues.toList(),
                        isConditionalGuard = it.isConditionalGuard,
                        firstLine = it.firstLine
                    )
                },
                dependencies = dependencies.distinctBy { Triple(it.kind, it.target, it.line) },
                dynamicBoundaries = dynamicBoundaries.distinctBy { it.expression to it.line },
                staticTables = staticTables.values.toList(),
                localSymbols = topLevelLocals.toList(),
                diagnostics = diagnostics.distinctBy { Triple(it.ruleId, it.startOffset, it.message) },
                foldRanges = foldRanges
                    .filter { it.endLine > it.startLine }
                    .distinctBy { it.startLine to it.endLine }
                    .sortedBy { it.startLine }
            )
        }

        private fun touchParam(name: String, line: Int): MutableParamInfo? {
            val clean = name.trim()
            if (clean.isEmpty() || clean in RESERVED_ARGS_METHODS) return null
            return params.getOrPut(clean) {
                MutableParamInfo(name = clean, firstLine = line)
            }
        }

        private fun addFold(span: LuaSpan, label: String) {
            if (span.endLine > span.startLine) {
                foldRanges.add(
                    LuaFoldRange(
                        startLine = (span.startLine - 1).coerceAtLeast(0),
                        endLine = (span.endLine - 1).coerceAtLeast(0),
                        label = label
                    )
                )
            }
        }

        private fun walkBlock(stmts: List<LuaStmt>, scope: Scope, isTopLevel: Boolean = false) {
            for (stmt in stmts) {
                walkStmt(stmt, scope, isTopLevel)
            }
        }

        private fun walkStmt(stmt: LuaStmt, scope: Scope, isTopLevel: Boolean) {
            when (stmt) {
                is LuaStmt.LocalDecl -> {
                    for ((idx, name) in stmt.names.withIndex()) {
                        scope.locals.add(name)
                        if (isTopLevel) topLevelLocals.add(name)
                        val init = stmt.values.getOrNull(idx)
                        if (init != null) {
                            classifyBinding(name, init, scope, stmt.span)
                        }
                    }
                    stmt.values.forEach { walkExpr(it, scope) }
                }

                is LuaStmt.LocalFuncDecl -> {
                    scope.locals.add(stmt.name)
                    if (isTopLevel) topLevelLocals.add(stmt.name)
                    addFold(stmt.span, "local function ${stmt.name}")
                    val fnScope = createFuncScope(scope, stmt.params)
                    walkBlock(stmt.body, fnScope)
                }

                is LuaStmt.FuncDecl -> {
                    val rootName = stmt.path.firstOrNull()
                    if (stmt.path.size == 1 && stmt.methodName == null && rootName != null && !scope.isLocal(rootName)) {
                        reportImplicitGlobal(rootName, stmt.span)
                    }
                    // Exported function: `function p.main(frame)`
                    if (exportedTableName != null && rootName == exportedTableName && stmt.path.size >= 2) {
                        val fnName = stmt.path.drop(1).joinToString(".")
                        exportedFunctions.add(
                            LuaExportedFunction(
                                name = fnName,
                                params = stmt.params,
                                hasVararg = stmt.hasVararg,
                                acceptsFrame = stmt.params.isNotEmpty(),
                                line = stmt.span.startLine,
                                startOffset = stmt.span.startOffset,
                                endOffset = stmt.span.endOffset
                            )
                        )
                    }
                    addFold(stmt.span, "function ${stmt.path.joinToString(".")}")
                    val fnScope = createFuncScope(scope, stmt.params)
                    walkBlock(stmt.body, fnScope)
                }

                is LuaStmt.Assign -> {
                    for ((idx, target) in stmt.targets.withIndex()) {
                        val value = stmt.values.getOrNull(idx)
                        when (target) {
                            is LuaExpr.IdentExpr -> {
                                if (!scope.isLocal(target.name) && target.name !in SCRIBUNTO_GLOBALS) {
                                    reportImplicitGlobal(target.name, target.span)
                                }
                                if (value != null) {
                                    classifyBinding(target.name, value, scope, stmt.span)
                                }
                            }
                            is LuaExpr.MemberExpr -> {
                                // `p.foo = function(frame) ... end`
                                val recv = target.receiver as? LuaExpr.IdentExpr
                                if (exportedTableName != null && recv?.name == exportedTableName && value is LuaExpr.FunctionExpr) {
                                    exportedFunctions.add(
                                        LuaExportedFunction(
                                            name = target.member,
                                            params = value.params,
                                            hasVararg = value.hasVararg,
                                            acceptsFrame = value.params.isNotEmpty(),
                                            line = stmt.span.startLine,
                                            startOffset = stmt.span.startOffset,
                                            endOffset = stmt.span.endOffset
                                        )
                                    )
                                }
                            }
                            is LuaExpr.IndexExpr -> {
                                val recv = target.receiver as? LuaExpr.IdentExpr
                                val key = (target.key as? LuaExpr.StringLit)?.value
                                if (exportedTableName != null && recv?.name == exportedTableName && key != null && value is LuaExpr.FunctionExpr) {
                                    exportedFunctions.add(
                                        LuaExportedFunction(
                                            name = key,
                                            params = value.params,
                                            hasVararg = value.hasVararg,
                                            acceptsFrame = value.params.isNotEmpty(),
                                            line = stmt.span.startLine,
                                            startOffset = stmt.span.startOffset,
                                            endOffset = stmt.span.endOffset
                                        )
                                    )
                                }
                            }
                            else -> Unit
                        }
                        walkExpr(target, scope)
                    }
                    stmt.values.forEach { walkExpr(it, scope) }
                }

                is LuaStmt.IfStmt -> {
                    addFold(stmt.span, "if")
                    for (branch in stmt.branches) {
                        // Flag any direct param access used in `if` condition as a conditional guard
                        markConditionParams(branch.condition, scope)
                        walkExpr(branch.condition, scope)
                        walkBlock(branch.body, Scope(parent = scope))
                    }
                    if (stmt.elseBody.isNotEmpty()) {
                        walkBlock(stmt.elseBody, Scope(parent = scope))
                    }
                }

                is LuaStmt.WhileStmt -> {
                    addFold(stmt.span, "while")
                    walkExpr(stmt.condition, scope)
                    loopDepth++
                    walkBlock(stmt.body, Scope(parent = scope))
                    loopDepth--
                }

                is LuaStmt.RepeatStmt -> {
                    addFold(stmt.span, "repeat")
                    val inner = Scope(parent = scope)
                    loopDepth++
                    walkBlock(stmt.body, inner)
                    loopDepth--
                    walkExpr(stmt.condition, inner)
                }

                is LuaStmt.NumericForStmt -> {
                    addFold(stmt.span, "for ${stmt.varName}")
                    walkExpr(stmt.start, scope)
                    walkExpr(stmt.limit, scope)
                    stmt.step?.let { walkExpr(it, scope) }
                    val inner = Scope(parent = scope).apply { locals.add(stmt.varName) }
                    loopDepth++
                    walkBlock(stmt.body, inner)
                    loopDepth--
                }

                is LuaStmt.GenericForStmt -> {
                    addFold(stmt.span, "for ${stmt.varNames.joinToString(", ")}")
                    // Detect `for k, v in pairs(args)` as explicit dynamic boundary
                    for (iter in stmt.iterators) {
                        if (iter is LuaExpr.CallExpr) {
                            val fnName = (iter.callee as? LuaExpr.IdentExpr)?.name
                            val firstArg = iter.args.firstOrNull()
                            if ((fnName == "pairs" || fnName == "ipairs") && firstArg != null && isArgsContainerExpr(firstArg, scope)) {
                                dynamicBoundaries.add(
                                    LuaDynamicBoundary(
                                        expression = "$fnName(args)",
                                        reason = "遍历参数表（含 Lua 动态逻辑，无法静态穷举所有键）",
                                        line = stmt.span.startLine,
                                        startOffset = stmt.span.startOffset,
                                        endOffset = stmt.span.endOffset
                                    )
                                )
                            }
                        }
                        walkExpr(iter, scope)
                    }
                    val inner = Scope(parent = scope).apply { locals.addAll(stmt.varNames) }
                    loopDepth++
                    walkBlock(stmt.body, inner)
                    loopDepth--
                }

                is LuaStmt.DoBlock -> {
                    addFold(stmt.span, "do")
                    walkBlock(stmt.body, Scope(parent = scope))
                }

                is LuaStmt.ReturnStmt -> {
                    stmt.values.forEach { walkExpr(it, scope) }
                }

                is LuaStmt.CallStmt -> {
                    walkExpr(stmt.call, scope)
                }

                is LuaStmt.BreakStmt -> Unit
            }
        }

        private fun createFuncScope(parent: Scope, params: List<String>): Scope {
            val fnScope = Scope(parent = parent)
            for (p in params) {
                fnScope.locals.add(p)
                if (p.equals("frame", ignoreCase = true) || p.endsWith("Frame")) {
                    fnScope.frameVars.add(p)
                } else if (p.equals("args", ignoreCase = true) || p.endsWith("Args")) {
                    fnScope.argsVars.add(p)
                }
            }
            return fnScope
        }

        private fun classifyBinding(varName: String, expr: LuaExpr, scope: Scope, span: LuaSpan) {
            when {
                // `local parent = frame:getParent()`
                expr is LuaExpr.MethodCallExpr && expr.method == "getParent" && isFrameExpr(expr.receiver, scope) -> {
                    scope.frameVars.add(varName)
                }
                // `local args = frame.args` or `frame:getParent().args`
                isArgsContainerExpr(expr, scope) -> {
                    scope.argsVars.add(varName)
                }
                // `local args = getArgs(frame)` or `libargs.namedDict(frame.args, ...)`
                expr is LuaExpr.CallExpr && isArgsHelperCall(expr) -> {
                    scope.argsVars.add(varName)
                }
                // `local varLua = mw.ext.VariablesLua`
                isVariablesLuaExpr(expr) -> {
                    scope.varLuaAliases.add(varName)
                }
                // Static lookup table: `local diff_dict = { ['E'] = 'Easy', ['N'] = 'Normal' }`
                expr is LuaExpr.TableLit && expr.fields.size >= 2 -> {
                    val keys = expr.fields.mapNotNull { (it.key as? LuaExpr.StringLit)?.value }
                    if (keys.size >= 2) {
                        staticTables[varName] = LuaStaticTableSummary(
                            tableName = varName,
                            keys = keys.take(40),
                            line = span.startLine
                        )
                    }
                }
            }
        }

        private fun walkExpr(expr: LuaExpr, scope: Scope) {
            when (expr) {
                is LuaExpr.FunctionExpr -> {
                    addFold(expr.span, "function")
                    val fnScope = createFuncScope(scope, expr.params)
                    walkBlock(expr.body, fnScope)
                }

                is LuaExpr.TableLit -> {
                    if (expr.span.endLine - expr.span.startLine >= 3) {
                        addFold(expr.span, "{ ... }")
                    }
                    for (field in expr.fields) {
                        field.key?.let { walkExpr(it, scope) }
                        walkExpr(field.value, scope)
                    }
                }

                is LuaExpr.UnaryExpr -> walkExpr(expr.operand, scope)

                is LuaExpr.BinaryExpr -> {
                    // Default value extraction: `args['foo'] or 'bar'`
                    if (expr.op == "or") {
                        val paramName = extractStaticParamKey(expr.left, scope)
                        val defaultText = extractSimpleLiteral(expr.right)
                        if (paramName != null && defaultText != null) {
                            val info = touchParam(paramName, expr.span.startLine)
                            if (info != null && info.defaultValue == null) {
                                info.defaultValue = defaultText
                            }
                        }
                    }
                    walkExpr(expr.left, scope)
                    walkExpr(expr.right, scope)
                }

                is LuaExpr.MemberExpr -> {
                    if (isArgsContainerExpr(expr.receiver, scope)) {
                        touchParam(expr.member, expr.span.startLine)
                    }
                    walkExpr(expr.receiver, scope)
                }

                is LuaExpr.IndexExpr -> {
                    if (isArgsContainerExpr(expr.receiver, scope)) {
                        when (val k = expr.key) {
                            is LuaExpr.StringLit -> touchParam(k.value, expr.span.startLine)
                            is LuaExpr.NumberLit -> touchParam(k.raw, expr.span.startLine)
                            else -> {
                                // Dynamic key access! Explicitly flag instead of guessing.
                                dynamicBoundaries.add(
                                    LuaDynamicBoundary(
                                        expression = "args[${summarizeExpr(k)}]",
                                        reason = "动态键访问（含 Lua 动态逻辑）",
                                        line = expr.span.startLine,
                                        startOffset = expr.span.startOffset,
                                        endOffset = expr.span.endOffset
                                    )
                                )
                            }
                        }
                    } else if (expr.receiver is LuaExpr.IdentExpr) {
                        // Static table lookup via parameter: `diff_dict[args['难度']]`
                        val tableSummary = staticTables[expr.receiver.name]
                        val paramName = extractStaticParamKey(expr.key, scope)
                        if (tableSummary != null && paramName != null) {
                            touchParam(paramName, expr.span.startLine)?.enumValues?.addAll(tableSummary.keys)
                        }
                    }
                    walkExpr(expr.receiver, scope)
                    walkExpr(expr.key, scope)
                }

                is LuaExpr.CallExpr -> {
                    inspectCallExpr(expr, scope)
                    walkExpr(expr.callee, scope)
                    expr.args.forEach { walkExpr(it, scope) }
                }

                is LuaExpr.MethodCallExpr -> {
                    inspectMethodCallExpr(expr, scope)
                    walkExpr(expr.receiver, scope)
                    expr.args.forEach { walkExpr(it, scope) }
                }

                else -> Unit
            }
        }

        private fun inspectCallExpr(call: LuaExpr.CallExpr, scope: Scope) {
            val dotted = flattenDottedName(call.callee)
            when (dotted) {
                "require" -> {
                    val target = (call.args.firstOrNull() as? LuaExpr.StringLit)?.value
                    if (!target.isNullOrBlank()) {
                        dependencies.add(
                            LuaCrossBoundaryDependency(
                                kind = LuaDependencyKind.REQUIRE_MODULE,
                                target = target,
                                line = call.span.startLine,
                                startOffset = call.span.startOffset,
                                endOffset = call.span.endOffset
                            )
                        )
                    }
                }
                "mw.loadData" -> {
                    val target = (call.args.firstOrNull() as? LuaExpr.StringLit)?.value
                    if (!target.isNullOrBlank()) {
                        dependencies.add(
                            LuaCrossBoundaryDependency(
                                kind = LuaDependencyKind.LOAD_DATA_MODULE,
                                target = target,
                                line = call.span.startLine,
                                startOffset = call.span.startOffset,
                                endOffset = call.span.endOffset
                            )
                        )
                    }
                }
                "mw.log", "mw.logObject" -> {
                    diagnostics.add(
                        LuaLintDiagnostic(
                            ruleId = "scribunto-debug-log",
                            severity = LuaLintSeverity.INFO,
                            message = "检测到调试输出 $dotted",
                            detail = "发布模块前建议移除遗留的调试日志调用",
                            line = call.span.startLine,
                            startOffset = call.span.startOffset,
                            endOffset = call.span.endOffset
                        )
                    )
                }
                "mw.title.new" -> {
                    if (loopDepth > 0) {
                        diagnostics.add(
                            LuaLintDiagnostic(
                                ruleId = "scribunto-expensive-loop",
                                severity = LuaLintSeverity.WARNING,
                                message = "循环内调用高开销接口 mw.title.new",
                                detail = "每次 mw.title.new 均计入高开销解析函数配额，循环调用易触发页面限额",
                                line = call.span.startLine,
                                startOffset = call.span.startOffset,
                                endOffset = call.span.endOffset
                            )
                        )
                    }
                }
                "mw.smw.ask", "mw.smw.getQueryResult" -> {
                    val q = (call.args.firstOrNull() as? LuaExpr.StringLit)?.value ?: "动态 SMW 查询"
                    dependencies.add(
                        LuaCrossBoundaryDependency(
                            kind = LuaDependencyKind.SMW_QUERY,
                            target = q.take(64),
                            line = call.span.startLine,
                            startOffset = call.span.startOffset,
                            endOffset = call.span.endOffset
                        )
                    )
                }
                "setmetatable" -> {
                    val mt = call.args.getOrNull(1) as? LuaExpr.TableLit
                    val hasIndex = mt?.fields?.any { (it.key as? LuaExpr.StringLit)?.value == "__index" } == true
                    if (hasIndex) {
                        dynamicBoundaries.add(
                            LuaDynamicBoundary(
                                expression = "setmetatable(..., { __index = ... })",
                                reason = "元表 __index 转发（含 Lua 动态逻辑）",
                                line = call.span.startLine,
                                startOffset = call.span.startOffset,
                                endOffset = call.span.endOffset
                            )
                        )
                    }
                }
                "mw.text.jsonDecode" -> {
                    dynamicBoundaries.add(
                        LuaDynamicBoundary(
                            expression = "mw.text.jsonDecode(...)",
                            reason = "外部 JSON 动态结构（含 Lua 动态逻辑）",
                            line = call.span.startLine,
                            startOffset = call.span.startOffset,
                            endOffset = call.span.endOffset
                        )
                    )
                }
            }

            // THBWiki `libargs.namedDict(frame.args, { 'a', { 'b', 'aliasB' } })`
            if (dotted != null && (dotted.endsWith(".namedDict") || dotted == "namedDict")) {
                val specTable = call.args.getOrNull(1) as? LuaExpr.TableLit
                if (specTable != null) {
                    for (field in specTable.fields) {
                        when (val v = field.value) {
                            is LuaExpr.StringLit -> touchParam(v.value, field.span.startLine)
                            is LuaExpr.TableLit -> {
                                val strings = v.fields.mapNotNull { (it.value as? LuaExpr.StringLit)?.value }
                                if (strings.isNotEmpty()) {
                                    val info = touchParam(strings.first(), field.span.startLine)
                                    info?.aliases?.addAll(strings.drop(1))
                                }
                            }
                            else -> Unit
                        }
                    }
                }
            }

            // `mw.ext.VariablesLua.var('x')` / `varLua.vardefine('x', ...)`
            if (call.callee is LuaExpr.MemberExpr) {
                val recv = call.callee.receiver
                val member = call.callee.member
                val isVarLua = isVariablesLuaExpr(recv) || (recv is LuaExpr.IdentExpr && scope.isVarLuaAlias(recv.name))
                if (isVarLua) {
                    val varName = (call.args.firstOrNull() as? LuaExpr.StringLit)?.value
                    if (!varName.isNullOrBlank()) {
                        val kind = if (member == "var" || member == "varexists") {
                            LuaDependencyKind.PAGE_VARIABLE_READ
                        } else {
                            LuaDependencyKind.PAGE_VARIABLE_WRITE
                        }
                        dependencies.add(
                            LuaCrossBoundaryDependency(
                                kind = kind,
                                target = varName,
                                line = call.span.startLine,
                                startOffset = call.span.startOffset,
                                endOffset = call.span.endOffset
                            )
                        )
                    }
                }
            }
        }

        private fun inspectMethodCallExpr(call: LuaExpr.MethodCallExpr, scope: Scope) {
            if (!isFrameExpr(call.receiver, scope)) return
            when (call.method) {
                "expandTemplate" -> {
                    val tableArg = call.args.firstOrNull() as? LuaExpr.TableLit
                    val titleVal = tableArg?.fields
                        ?.firstOrNull { (it.key as? LuaExpr.StringLit)?.value == "title" }
                        ?.value
                    val titleStr = (titleVal as? LuaExpr.StringLit)?.value ?: "动态模板"
                    dependencies.add(
                        LuaCrossBoundaryDependency(
                            kind = LuaDependencyKind.EXPAND_TEMPLATE,
                            target = titleStr,
                            line = call.span.startLine,
                            startOffset = call.span.startOffset,
                            endOffset = call.span.endOffset
                        )
                    )
                }
                "callParserFunction" -> {
                    val first = call.args.firstOrNull()
                    val fnName = when (first) {
                        is LuaExpr.StringLit -> first.value
                        is LuaExpr.TableLit -> (first.fields.firstOrNull {
                            (it.key as? LuaExpr.StringLit)?.value == "name"
                        }?.value as? LuaExpr.StringLit)?.value
                        else -> null
                    }
                    if (!fnName.isNullOrBlank()) {
                        dependencies.add(
                            LuaCrossBoundaryDependency(
                                kind = LuaDependencyKind.PARSER_FUNCTION,
                                target = fnName,
                                line = call.span.startLine,
                                startOffset = call.span.startOffset,
                                endOffset = call.span.endOffset
                            )
                        )
                    }
                }
            }
        }

        private fun markConditionParams(cond: LuaExpr, scope: Scope) {
            val direct = extractStaticParamKey(cond, scope)
            if (direct != null) {
                touchParam(direct, cond.span.startLine)?.isConditionalGuard = true
                return
            }
            when (cond) {
                is LuaExpr.UnaryExpr -> markConditionParams(cond.operand, scope)
                is LuaExpr.BinaryExpr -> {
                    markConditionParams(cond.left, scope)
                    markConditionParams(cond.right, scope)
                }
                else -> Unit
            }
        }

        private fun reportImplicitGlobal(name: String, span: LuaSpan) {
            diagnostics.add(
                LuaLintDiagnostic(
                    ruleId = "scribunto-implicit-global",
                    severity = LuaLintSeverity.WARNING,
                    message = "隐式全局变量赋值 '$name'",
                    detail = "Scribunto 沙箱通常禁止写入未声明的全局变量，建议改用 local $name",
                    line = span.startLine,
                    startOffset = span.startOffset,
                    endOffset = span.endOffset
                )
            )
        }

        private fun isFrameExpr(expr: LuaExpr, scope: Scope): Boolean = when (expr) {
            is LuaExpr.IdentExpr -> scope.isFrameVar(expr.name)
            is LuaExpr.MethodCallExpr -> expr.method == "getParent" && isFrameExpr(expr.receiver, scope)
            else -> false
        }

        private fun isArgsContainerExpr(expr: LuaExpr, scope: Scope): Boolean = when (expr) {
            is LuaExpr.IdentExpr -> scope.isArgsVar(expr.name)
            is LuaExpr.MemberExpr -> expr.member == "args" && isFrameExpr(expr.receiver, scope)
            else -> false
        }

        private fun isArgsHelperCall(call: LuaExpr.CallExpr): Boolean {
            val name = flattenDottedName(call.callee) ?: return false
            return name == "getArgs" || name.endsWith(".getArgs") ||
                name == "namedDict" || name.endsWith(".namedDict") ||
                name == "namedList" || name.endsWith(".namedList") ||
                name == "normalize_args" || name.endsWith(".normalize_args")
        }

        private fun isVariablesLuaExpr(expr: LuaExpr): Boolean =
            flattenDottedName(expr) == "mw.ext.VariablesLua"

        private fun extractStaticParamKey(expr: LuaExpr, scope: Scope): String? = when (expr) {
            is LuaExpr.MemberExpr -> if (isArgsContainerExpr(expr.receiver, scope)) expr.member else null
            is LuaExpr.IndexExpr -> if (isArgsContainerExpr(expr.receiver, scope)) {
                when (val k = expr.key) {
                    is LuaExpr.StringLit -> k.value
                    is LuaExpr.NumberLit -> k.raw
                    else -> null
                }
            } else null
            else -> null
        }

        private fun extractSimpleLiteral(expr: LuaExpr): String? = when (expr) {
            is LuaExpr.StringLit -> if (expr.value.isEmpty()) "\"\"" else expr.value.take(32)
            is LuaExpr.NumberLit -> expr.raw
            is LuaExpr.BoolLit -> expr.value.toString()
            else -> null
        }

        private fun flattenDottedName(expr: LuaExpr): String? = when (expr) {
            is LuaExpr.IdentExpr -> expr.name
            is LuaExpr.MemberExpr -> flattenDottedName(expr.receiver)?.let { "$it.${expr.member}" }
            else -> null
        }

        private fun summarizeExpr(expr: LuaExpr): String = when (expr) {
            is LuaExpr.IdentExpr -> expr.name
            is LuaExpr.StringLit -> "'${expr.value.take(16)}'"
            is LuaExpr.NumberLit -> expr.raw
            is LuaExpr.BinaryExpr -> "${summarizeExpr(expr.left)} ${expr.op} ${summarizeExpr(expr.right)}"
            is LuaExpr.CallExpr -> "${flattenDottedName(expr.callee) ?: "fn"}(...)"
            is LuaExpr.MethodCallExpr -> "...:${expr.method}(...)"
            else -> "..."
        }
    }
}
