package cc.thbwiki.reader.data.lua.console

import androidx.compose.runtime.Immutable
import kotlinx.serialization.Serializable

@Immutable
data class ScribuntoConsoleResponse(
    val isError: Boolean,
    val returnValue: String = "",
    val printOutput: String = "",
    val errorMessage: String? = null,
    val errorLine: Int? = null,
    val sessionId: Long? = null,
    val sessionSize: Int = 0,
    val sessionMaxSize: Int = 0,
    val sessionIsNew: Boolean = false,
    val durationMs: Long = 0L
)

@Immutable
data class ScribuntoConsoleEntry(
    val id: Long,
    val question: String,
    val response: ScribuntoConsoleResponse
)

@Serializable
enum class LuaTestMatchMode {
    NOT_ERROR,
    EXACT,
    CONTAINS,
    REGEX
}

@Immutable
@Serializable
data class LuaUnitTestCase(
    val id: String,
    val name: String,
    val functionName: String,
    val pageTitle: String = "",
    val args: Map<String, String> = emptyMap(),
    val matchMode: LuaTestMatchMode = LuaTestMatchMode.NOT_ERROR,
    val expected: String = ""
)

@Immutable
data class LuaUnitTestResult(
    val testId: String,
    val name: String,
    val passed: Boolean,
    val actual: String = "",
    val expected: String = "",
    val printOutput: String = "",
    val errorMessage: String? = null,
    val errorLine: Int? = null,
    val durationMs: Long = 0L
)
