package cc.thbwiki.reader.data.settings

import cc.thbwiki.reader.data.auth.AuthRepository
import cc.thbwiki.reader.data.network.MediaWikiApiException
import cc.thbwiki.reader.data.network.ThbWikiApiClient
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.IOException

/**
 * Network gateway contract for reading and incrementally writing MediaWiki user preferences.
 */
interface WikiAccountPreferencesGateway {
    suspend fun fetchUserOptions(): Map<String, String?>
    suspend fun updateUserOptions(changes: Map<String, String?>)
}

/**
 * MediaWiki `action=query&meta=userinfo&uiprop=options` and `POST action=options` client.
 *
 * Reuses [ThbWikiApiClient]'s authenticated cookie session and [AuthRepository.executeWithCsrfRetry]
 * for automatic CSRF token acquisition and single silent `badtoken` retry.
 */
class WikiAccountPreferencesApi(
    private val apiClient: ThbWikiApiClient,
    private val authRepository: AuthRepository
) : WikiAccountPreferencesGateway {

    companion object {
        private const val UNIT_SEPARATOR = '\u001F'

        fun buildFetchUserOptionsParams(): Map<String, String> = mapOf(
            "action" to "query",
            "meta" to "userinfo",
            "uiprop" to "options"
        )

        /**
         * Encodes incremental option changes for MediaWiki's `action=options` `change` parameter.
         * - Non-null value: `key=value`
         * - Null value: `key` (instructs MediaWiki to reset to site default)
         * - Falls back to MediaWiki's `\u001F` Unit Separator multi-value prefix if any entry
         *   contains `|`.
         */
        fun encodeChangeParam(changes: Map<String, String?>): String {
            if (changes.isEmpty()) return ""
            val entries = changes.entries.map { (key, value) ->
                val cleanKey = key.trim()
                require(cleanKey.isNotEmpty()) { "Option key must not be blank" }
                if (value == null) cleanKey else "$cleanKey=$value"
            }
            val needsUnitSeparator = entries.any { it.contains('|') }
            return if (needsUnitSeparator) {
                buildString {
                    append(UNIT_SEPARATOR)
                    append(entries.joinToString(UNIT_SEPARATOR.toString()))
                }
            } else {
                entries.joinToString("|")
            }
        }

        fun buildUpdateOptionsParams(
            changes: Map<String, String?>,
            csrfToken: String
        ): Map<String, String> {
            require(changes.isNotEmpty()) { "Changes map must not be empty" }
            require(csrfToken.isNotBlank()) { "Missing CSRF token" }
            return linkedMapOf(
                "action" to "options",
                "change" to encodeChangeParam(changes),
                "assert" to "user",
                "token" to csrfToken
            )
        }

        fun parseUserOptionsJson(root: JsonObject): Map<String, String?> {
            checkApiError(root)
            val info = root["query"]?.jsonObject?.get("userinfo")?.jsonObject
                ?: throw IOException("响应缺少 userinfo 字段")
            val isAnon = info["anon"]?.jsonPrimitive?.booleanOrNull == true ||
                info["anon"]?.jsonPrimitive?.contentOrNull.equals("true", ignoreCase = true)
            if (isAnon) {
                throw MediaWikiApiException("notloggedin", "当前登录态已失效，请重新登录")
            }
            val optionsObj = info["options"]?.jsonObject ?: return emptyMap()
            val result = LinkedHashMap<String, String?>(optionsObj.size)
            for ((key, element) in optionsObj) {
                result[key] = when (element) {
                    is JsonNull -> null
                    is JsonPrimitive -> element.contentOrNull
                    else -> element.toString()
                }
            }
            return result
        }

        internal fun parseUpdateOptionsJson(root: JsonObject) {
            checkApiError(root)
            val status = root["options"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
            if (status.isNotEmpty() && !status.equals("success", ignoreCase = true)) {
                throw MediaWikiApiException(
                    code = "options_failed",
                    info = "保存账号设置失败（$status）"
                )
            }
        }

        private fun checkApiError(root: JsonObject) {
            val err = root["error"]?.jsonObject ?: return
            val code = err["code"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
            val info = err["info"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
            throw MediaWikiApiException(
                code = code.ifBlank { "api_error" },
                info = info.ifBlank { "服务器返回未知错误" }
            )
        }
    }

    override suspend fun fetchUserOptions(): Map<String, String?> {
        return try {
            val root = apiClient.getJson(
                params = buildFetchUserOptionsParams(),
                bypassCache = true
            )
            parseUserOptionsJson(root)
        } catch (e: MediaWikiApiException) {
            if (e.code.equals("notloggedin", ignoreCase = true) ||
                e.code.equals("assertuserfailed", ignoreCase = true)
            ) {
                authRepository.handleSessionExpired()
            }
            throw e
        }
    }

    override suspend fun updateUserOptions(changes: Map<String, String?>) {
        if (changes.isEmpty()) return
        authRepository.executeWithCsrfRetry(requireAuthenticated = true) { csrfToken ->
            val root = apiClient.postFormJson(
                params = buildUpdateOptionsParams(changes = changes, csrfToken = csrfToken)
            )
            parseUpdateOptionsJson(root)
        }
    }
}
