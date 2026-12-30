package cc.thbwiki.reader.data.lua.console

import cc.thbwiki.reader.data.auth.AuthRepository
import cc.thbwiki.reader.data.network.MediaWikiApiException
import cc.thbwiki.reader.data.network.ThbWikiApiClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import java.io.File

@Serializable
private data class PersistedLuaTestsFile(
    val version: Int = 1,
    val byModule: Map<String, List<LuaUnitTestCase>> = emptyMap()
)

/**
 * Online Scribunto Lua debug console & batch unit-test runner backed by MediaWiki's
 * `POST api.php?action=scribunto-console`.
 *
 * Key robustness guarantees:
 * - Dirty-content awareness: tracks `(title, sessionId, lastContentHash)` and automatically
 *   resends the unsaved editor draft `content` whenever the code changes or the server
 *   evicts the session (`sessionIsNew == true`).
 * - Single-request batch unit testing: packs all enabled cases into one `pcall`-isolated
 *   Lua script returning `mw.text.jsonEncode(...)` to avoid rate-limiting.
 * - Local per-module test persistence in JSON without touching Room schemas.
 */
class ScribuntoConsoleRepository(
    private val apiClient: ThbWikiApiClient,
    private val authRepository: AuthRepository? = null,
    private val storageFile: File? = null
) {
    private val sessionMutex = Mutex()
    private var activeTitle: String? = null
    private var activeSessionId: Long? = null
    private var lastContentHash: Int? = null

    private val storeMutex = Mutex()
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        prettyPrint = false
    }

    suspend fun evaluate(
        title: String,
        content: String,
        question: String,
        forceClear: Boolean = false
    ): ScribuntoConsoleResponse = sessionMutex.withLock {
        val cleanTitle = title.trim()
        val cleanQuestion = question.trim()
        require(cleanTitle.isNotEmpty()) { "模块标题不能为空" }
        require(cleanQuestion.isNotEmpty()) { "请输入调试指令" }

        val contentHash = content.hashCode()
        val needsFullSync = forceClear ||
            activeTitle != cleanTitle ||
            activeSessionId == null ||
            lastContentHash != contentHash

        val params = buildConsoleParams(
            title = cleanTitle,
            content = if (needsFullSync) content else null,
            sessionId = if (needsFullSync) null else activeSessionId,
            question = cleanQuestion,
            clear = forceClear
        )

        val startNs = System.nanoTime()
        val root = executeConsolePost(params)
        val elapsedMs = ((System.nanoTime() - startNs) / 1_000_000L).coerceAtLeast(1L)
        var parsed = parseConsoleResponse(root, durationMs = elapsedMs)

        // Session self-healing: if server dropped our old session while we omitted `content`, resend once with full `content`.
        if (!needsFullSync && parsed.sessionIsNew) {
            val retryParams = buildConsoleParams(
                title = cleanTitle,
                content = content,
                sessionId = null,
                question = cleanQuestion,
                clear = true
            )
            val retryStartNs = System.nanoTime()
            val retryRoot = executeConsolePost(retryParams)
            val retryMs = ((System.nanoTime() - retryStartNs) / 1_000_000L).coerceAtLeast(1L)
            parsed = parseConsoleResponse(retryRoot, durationMs = retryMs)
        }

        activeTitle = cleanTitle
        activeSessionId = parsed.sessionId
        lastContentHash = contentHash
        parsed
    }

    suspend fun clearSession(title: String, content: String): Boolean = sessionMutex.withLock {
        val oldSession = activeSessionId
        activeTitle = title.trim()
        activeSessionId = null
        lastContentHash = null
        if (oldSession != null) {
            runCatching {
                executeConsolePost(
                    buildConsoleParams(
                        title = title.trim(),
                        content = content,
                        sessionId = oldSession,
                        question = "=nil",
                        clear = true
                    )
                )
            }
        }
        true
    }

    /**
     * Runs all [cases] in a single `action=scribunto-console` call against the unsaved [content].
     */
    suspend fun runUnitTests(
        title: String,
        content: String,
        cases: List<LuaUnitTestCase>
    ): List<LuaUnitTestResult> {
        if (cases.isEmpty()) return emptyList()
        val script = buildBatchTestScript(cases)
        val resp = evaluate(
            title = title,
            content = content,
            question = script,
            forceClear = true
        )
        if (resp.isError) {
            return cases.map { tc ->
                LuaUnitTestResult(
                    testId = tc.id,
                    name = tc.name,
                    passed = false,
                    expected = tc.expected,
                    printOutput = resp.printOutput,
                    errorMessage = resp.errorMessage ?: "执行失败",
                    errorLine = resp.errorLine,
                    durationMs = resp.durationMs
                )
            }
        }
        return parseBatchTestResults(
            rawReturn = resp.returnValue,
            cases = cases,
            totalDurationMs = resp.durationMs,
            printOutput = resp.printOutput
        )
    }

    suspend fun loadTestCases(moduleTitle: String): List<LuaUnitTestCase> = storeMutex.withLock {
        val file = storageFile ?: return emptyList()
        withContext(Dispatchers.IO) {
            if (!file.exists()) return@withContext emptyList()
            runCatching {
                val parsed = json.decodeFromString<PersistedLuaTestsFile>(file.readText())
                parsed.byModule[normalizeModuleKey(moduleTitle)].orEmpty()
            }.getOrDefault(emptyList())
        }
    }

    suspend fun saveTestCases(moduleTitle: String, cases: List<LuaUnitTestCase>) = storeMutex.withLock {
        val file = storageFile ?: return@withLock
        withContext(Dispatchers.IO) {
            val current = if (file.exists()) {
                runCatching {
                    json.decodeFromString<PersistedLuaTestsFile>(file.readText())
                }.getOrDefault(PersistedLuaTestsFile())
            } else {
                PersistedLuaTestsFile()
            }
            val updatedMap = current.byModule.toMutableMap()
            val key = normalizeModuleKey(moduleTitle)
            if (cases.isEmpty()) {
                updatedMap.remove(key)
            } else {
                updatedMap[key] = cases
            }
            file.parentFile?.mkdirs()
            file.writeText(json.encodeToString(PersistedLuaTestsFile(byModule = updatedMap)))
        }
    }

    private suspend fun executeConsolePost(baseParams: Map<String, String>): JsonObject {
        val first = apiClient.postFormJson(baseParams)
        val errCode = first["error"]?.jsonObject?.get("code")?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
        if ((errCode.equals("missingparam", ignoreCase = true) ||
                errCode.equals("badtoken", ignoreCase = true) ||
                errCode.equals("notoken", ignoreCase = true)) && authRepository != null
        ) {
            return authRepository.executeWithCsrfRetry { token ->
                val withToken = baseParams.toMutableMap().apply { put("token", token) }
                val res = apiClient.postFormJson(withToken)
                val retryErr = res["error"]?.jsonObject?.get("code")?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                if (retryErr.equals("badtoken", ignoreCase = true)) {
                    throw MediaWikiApiException("badtoken", "CSRF 令牌已失效")
                }
                res
            }
        }
        return first
    }

    companion object {
        private val ERROR_LINE_REGEX = Regex("""(?:at line\s+(\d+)|:(\d+):)""", RegexOption.IGNORE_CASE)

        private fun normalizeModuleKey(title: String): String =
            title.trim().replace('_', ' ')

        fun buildConsoleParams(
            title: String,
            content: String?,
            sessionId: Long?,
            question: String,
            clear: Boolean = false
        ): Map<String, String> = buildMap {
            put("action", "scribunto-console")
            put("title", title)
            put("question", question)
            if (content != null) {
                put("content", content)
            }
            if (sessionId != null) {
                put("session", sessionId.toString())
            }
            if (clear) {
                put("clear", "1")
            }
        }

        fun parseConsoleResponse(root: JsonObject, durationMs: Long = 0L): ScribuntoConsoleResponse {
            val apiError = root["error"]?.jsonObject
            if (apiError != null) {
                val info = apiError["info"]?.jsonPrimitive?.contentOrNull
                    ?: apiError["code"]?.jsonPrimitive?.contentOrNull
                    ?: "请求失败"
                return ScribuntoConsoleResponse(
                    isError = true,
                    errorMessage = info,
                    errorLine = extractErrorLine(info),
                    durationMs = durationMs
                )
            }

            val type = root["type"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
            val isError = type.equals("error", ignoreCase = true)
            val returnVal = root["return"]?.jsonPrimitive?.contentOrNull.orEmpty()
            val printOut = root["print"]?.jsonPrimitive?.contentOrNull.orEmpty()
            val rawError = root["message"]?.jsonPrimitive?.contentOrNull
                ?: root["messagename"]?.jsonPrimitive?.contentOrNull
            val sessionId = root["session"]?.jsonPrimitive?.longOrNull
            val sessionSize = root["sessionSize"]?.jsonPrimitive?.intOrNull ?: 0
            val sessionMaxSize = root["sessionMaxSize"]?.jsonPrimitive?.intOrNull ?: 0
            val sessionIsNew = root["sessionIsNew"]?.jsonPrimitive?.booleanOrNull == true ||
                (root.containsKey("sessionIsNew") &&
                    !root["sessionIsNew"]?.jsonPrimitive?.contentOrNull.equals("false", ignoreCase = true))

            return ScribuntoConsoleResponse(
                isError = isError,
                returnValue = returnVal,
                printOutput = printOut,
                errorMessage = if (isError) rawError ?: "Lua 运行错误" else null,
                errorLine = if (isError) extractErrorLine(rawError.orEmpty()) else null,
                sessionId = sessionId,
                sessionSize = sessionSize,
                sessionMaxSize = sessionMaxSize,
                sessionIsNew = sessionIsNew,
                durationMs = durationMs
            )
        }

        fun extractErrorLine(message: String): Int? {
            val m = ERROR_LINE_REGEX.find(message) ?: return null
            return m.groupValues[1].ifEmpty { m.groupValues[2] }.toIntOrNull()
        }

        fun escapeLuaString(input: String): String {
            val sb = StringBuilder(input.length + 2)
            sb.append('"')
            for (ch in input) {
                when (ch) {
                    '\\' -> sb.append("\\\\")
                    '"' -> sb.append("\\\"")
                    '\n' -> sb.append("\\n")
                    '\r' -> sb.append("\\r")
                    '\t' -> sb.append("\\t")
                    else -> sb.append(ch)
                }
            }
            sb.append('"')
            return sb.toString()
        }

        /**
         * Builds an interactive REPL command invoking `p[fnName]` with a mock child frame.
         */
        fun buildInvokeQuestion(
            functionName: String,
            args: Map<String, String>,
            pageTitle: String = ""
        ): String {
            val argsLiteral = args.entries.joinToString(", ") { (k, v) ->
                val numKey = k.trim().toIntOrNull()
                if (numKey != null && numKey > 0) {
                    "[$numKey] = ${escapeLuaString(v)}"
                } else {
                    "[${escapeLuaString(k)}] = ${escapeLuaString(v)}"
                }
            }
            val titlePart = if (pageTitle.isNotBlank()) {
                "title = ${escapeLuaString(pageTitle)}, "
            } else ""
            return "=p[${escapeLuaString(functionName)}](mw.getCurrentFrame():newChild{ ${titlePart}args = { $argsLiteral } })"
        }

        /**
         * Compiles multiple [LuaUnitTestCase] entries into one self-contained `pcall`-isolated
         * Lua expression returning JSON so all tests run in a single HTTP request.
         */
        fun buildBatchTestScript(cases: List<LuaUnitTestCase>): String {
            val sb = StringBuilder()
            sb.append("=(function() local __out = {}; local __base = mw.getCurrentFrame(); ")
            for (tc in cases) {
                val argsLiteral = tc.args.entries.joinToString(", ") { (k, v) ->
                    val numKey = k.trim().toIntOrNull()
                    if (numKey != null && numKey > 0) {
                        "[$numKey] = ${escapeLuaString(v)}"
                    } else {
                        "[${escapeLuaString(k)}] = ${escapeLuaString(v)}"
                    }
                }
                val titlePart = if (tc.pageTitle.isNotBlank()) {
                    "title = ${escapeLuaString(tc.pageTitle)}, "
                } else ""
                sb.append("do local __fn = p[${escapeLuaString(tc.functionName)}]; ")
                sb.append("if type(__fn) ~= 'function' then table.insert(__out, { id = ${escapeLuaString(tc.id)}, ok = false, err = '函数不存在: ' .. ${escapeLuaString(tc.functionName)} }) ")
                sb.append("else local __f = __base:newChild{ ${titlePart}args = { $argsLiteral } }; ")
                sb.append("local __ok, __res = pcall(__fn, __f); ")
                sb.append("if __ok then table.insert(__out, { id = ${escapeLuaString(tc.id)}, ok = true, val = tostring(__res == nil and '' or __res) }) ")
                sb.append("else table.insert(__out, { id = ${escapeLuaString(tc.id)}, ok = false, err = tostring(__res) }) end end end; ")
            }
            sb.append("return mw.text.jsonEncode(__out) end)()")
            return sb.toString()
        }

        fun parseBatchTestResults(
            rawReturn: String,
            cases: List<LuaUnitTestCase>,
            totalDurationMs: Long = 0L,
            printOutput: String = ""
        ): List<LuaUnitTestResult> {
            val trimmed = rawReturn.trim()
            val perCaseMs = if (cases.isNotEmpty()) (totalDurationMs / cases.size).coerceAtLeast(1L) else 0L
            val parsedArray = runCatching {
                Json.parseToJsonElement(trimmed).jsonArray
            }.getOrNull() ?: return cases.map { tc ->
                LuaUnitTestResult(
                    testId = tc.id,
                    name = tc.name,
                    passed = false,
                    actual = trimmed,
                    expected = tc.expected,
                    printOutput = printOutput,
                    errorMessage = "测试输出格式无效",
                    durationMs = perCaseMs
                )
            }

            val byId = parsedArray.mapNotNull { el ->
                val obj = el.jsonObject
                val id = obj["id"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
                id to obj
            }.toMap()

            return cases.map { tc ->
                val obj = byId[tc.id]
                if (obj == null) {
                    LuaUnitTestResult(
                        testId = tc.id,
                        name = tc.name,
                        passed = false,
                        expected = tc.expected,
                        errorMessage = "未返回结果",
                        durationMs = perCaseMs
                    )
                } else {
                    val ok = obj["ok"]?.jsonPrimitive?.booleanOrNull == true
                    val actual = obj["val"]?.jsonPrimitive?.contentOrNull.orEmpty()
                    val err = obj["err"]?.jsonPrimitive?.contentOrNull
                    val passed = if (!ok) {
                        false
                    } else {
                        when (tc.matchMode) {
                            LuaTestMatchMode.NOT_ERROR -> true
                            LuaTestMatchMode.EXACT -> actual.trim() == tc.expected.trim()
                            LuaTestMatchMode.CONTAINS -> actual.contains(tc.expected)
                            LuaTestMatchMode.REGEX -> runCatching { Regex(tc.expected).containsMatchIn(actual) }.getOrDefault(false)
                        }
                    }
                    LuaUnitTestResult(
                        testId = tc.id,
                        name = tc.name,
                        passed = passed,
                        actual = actual,
                        expected = tc.expected,
                        printOutput = printOutput,
                        errorMessage = if (!ok) err else if (!passed) "输出不匹配" else null,
                        errorLine = if (!ok && err != null) extractErrorLine(err) else null,
                        durationMs = perCaseMs
                    )
                }
            }
        }
    }
}
