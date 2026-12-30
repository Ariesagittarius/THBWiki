package cc.thbwiki.reader.data.lua.ast

data class LuaSpan(
    val startOffset: Int,
    val endOffset: Int,
    val startLine: Int,
    val endLine: Int
)

data class LuaSyntaxError(
    val message: String,
    val startOffset: Int,
    val endOffset: Int,
    val line: Int,
    val column: Int
)

data class LuaChunk(
    val statements: List<LuaStmt>,
    val errors: List<LuaSyntaxError>,
    val span: LuaSpan
)

sealed interface LuaStmt {
    val span: LuaSpan

    data class LocalDecl(
        val names: List<String>,
        val values: List<LuaExpr>,
        override val span: LuaSpan
    ) : LuaStmt

    data class Assign(
        val targets: List<LuaExpr>,
        val values: List<LuaExpr>,
        override val span: LuaSpan
    ) : LuaStmt

    data class FuncDecl(
        val path: List<String>,
        val methodName: String?,
        val params: List<String>,
        val hasVararg: Boolean,
        val body: List<LuaStmt>,
        override val span: LuaSpan
    ) : LuaStmt

    data class LocalFuncDecl(
        val name: String,
        val params: List<String>,
        val hasVararg: Boolean,
        val body: List<LuaStmt>,
        override val span: LuaSpan
    ) : LuaStmt

    data class ReturnStmt(
        val values: List<LuaExpr>,
        override val span: LuaSpan
    ) : LuaStmt

    data class IfBranch(
        val condition: LuaExpr,
        val body: List<LuaStmt>,
        val span: LuaSpan
    )

    data class IfStmt(
        val branches: List<IfBranch>,
        val elseBody: List<LuaStmt>,
        override val span: LuaSpan
    ) : LuaStmt

    data class WhileStmt(
        val condition: LuaExpr,
        val body: List<LuaStmt>,
        override val span: LuaSpan
    ) : LuaStmt

    data class RepeatStmt(
        val body: List<LuaStmt>,
        val condition: LuaExpr,
        override val span: LuaSpan
    ) : LuaStmt

    data class NumericForStmt(
        val varName: String,
        val start: LuaExpr,
        val limit: LuaExpr,
        val step: LuaExpr?,
        val body: List<LuaStmt>,
        override val span: LuaSpan
    ) : LuaStmt

    data class GenericForStmt(
        val varNames: List<String>,
        val iterators: List<LuaExpr>,
        val body: List<LuaStmt>,
        override val span: LuaSpan
    ) : LuaStmt

    data class DoBlock(
        val body: List<LuaStmt>,
        override val span: LuaSpan
    ) : LuaStmt

    data class CallStmt(
        val call: LuaExpr,
        override val span: LuaSpan
    ) : LuaStmt

    data class BreakStmt(
        override val span: LuaSpan
    ) : LuaStmt
}

sealed interface LuaExpr {
    val span: LuaSpan

    data class NilLit(override val span: LuaSpan) : LuaExpr
    data class BoolLit(val value: Boolean, override val span: LuaSpan) : LuaExpr
    data class NumberLit(val raw: String, override val span: LuaSpan) : LuaExpr
    data class StringLit(val value: String, override val span: LuaSpan) : LuaExpr
    data class VarargLit(override val span: LuaSpan) : LuaExpr
    data class IdentExpr(val name: String, override val span: LuaSpan) : LuaExpr

    data class TableField(
        val key: LuaExpr?, // null = positional array element
        val value: LuaExpr,
        val span: LuaSpan
    )

    data class TableLit(
        val fields: List<TableField>,
        override val span: LuaSpan
    ) : LuaExpr

    data class FunctionExpr(
        val params: List<String>,
        val hasVararg: Boolean,
        val body: List<LuaStmt>,
        override val span: LuaSpan
    ) : LuaExpr

    data class UnaryExpr(
        val op: String,
        val operand: LuaExpr,
        override val span: LuaSpan
    ) : LuaExpr

    data class BinaryExpr(
        val op: String,
        val left: LuaExpr,
        val right: LuaExpr,
        override val span: LuaSpan
    ) : LuaExpr

    data class IndexExpr(
        val receiver: LuaExpr,
        val key: LuaExpr,
        override val span: LuaSpan
    ) : LuaExpr

    data class MemberExpr(
        val receiver: LuaExpr,
        val member: String,
        override val span: LuaSpan
    ) : LuaExpr

    data class CallExpr(
        val callee: LuaExpr,
        val args: List<LuaExpr>,
        override val span: LuaSpan
    ) : LuaExpr

    data class MethodCallExpr(
        val receiver: LuaExpr,
        val method: String,
        val args: List<LuaExpr>,
        override val span: LuaSpan
    ) : LuaExpr
}
