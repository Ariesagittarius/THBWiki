package cc.thbwiki.reader.data.auth

import androidx.compose.runtime.Immutable
import cc.thbwiki.reader.data.model.WikiUserAccountKind
import cc.thbwiki.reader.data.model.WikiUserGroupBadge
import cc.thbwiki.reader.data.model.WikiUserGroupCatalog
import cc.thbwiki.reader.data.model.WikiUserInfo
import cc.thbwiki.reader.data.network.MediaWikiApiException
import cc.thbwiki.reader.data.network.NetworkErrorFormatter
import cc.thbwiki.reader.data.network.ThbWikiApiClient
import cc.thbwiki.reader.data.network.ThbWikiSiteConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.IOException

@Immutable
data class AuthUserSession(
    val userId: Int,
    val username: String,
    val editCount: Int = 0,
    val groups: List<String> = emptyList(),
    val registrationIso: String? = null,
    val isBlocked: Boolean = false
) {
    val avatarUrl: String
        get() = ThbWikiSiteConfig.avatarUrl(userId)

    val badges: List<WikiUserGroupBadge>
        get() = WikiUserGroupCatalog.resolveBadges(groups, WikiUserAccountKind.REGISTERED)

    fun toWikiUserInfo(): WikiUserInfo = WikiUserInfo(
        userId = userId,
        username = username,
        editCount = editCount,
        registrationIso = registrationIso,
        groups = groups,
        accountKind = WikiUserAccountKind.REGISTERED
    )
}

@Immutable
sealed interface AuthSessionState {
    @Immutable
    data object LoggedOut : AuthSessionState

    @Immutable
    data class LoggingIn(val username: String = "") : AuthSessionState

    @Immutable
    data class LoggedIn(val user: AuthUserSession) : AuthSessionState

    @Immutable
    data class Error(
        val message: String,
        val code: String? = null,
        val recoverable: Boolean = true
    ) : AuthSessionState
}

/**
 * MediaWiki `action=clientlogin` / `meta=tokens` / `meta=userinfo` / `action=logout`
 * authentication repository with global [StateFlow] state machine and silent `badtoken` retry.
 *
 * Security invariants:
 * - Never logs, caches, or persists plaintext user passwords.
 * - Persists only encrypted session cookies via [PersistentCookieJar].
 */
class AuthRepository(
    private val apiClient: ThbWikiApiClient,
    private val cookieJar: PersistentCookieJar,
    private val activeHostProvider: () -> String = { ThbWikiSiteConfig.PRIMARY_HOST },
    private val returnUrlProvider: () -> String = { "${ThbWikiSiteConfig.SITE_BASE}/" }
) {
    companion object {
        const val ANONYMOUS_CSRF_TOKEN = "+\\"

        internal fun buildClientLoginParams(
            username: String,
            password: String,
            loginToken: String,
            rememberMe: Boolean,
            returnUrl: String
        ): Map<String, String> = buildMap {
            put("action", "clientlogin")
            put("username", username)
            put("password", password)
            put("logintoken", loginToken)
            put("loginreturnurl", returnUrl)
            put("loginmessageformat", "wikitext")
            // MediaWiki treats any non-absent boolean checkbox field as true, so omit when false.
            if (rememberMe) {
                put("rememberMe", "1")
            }
        }
    }

    private val _sessionState = MutableStateFlow<AuthSessionState>(AuthSessionState.LoggedOut)
    val sessionState: StateFlow<AuthSessionState> = _sessionState.asStateFlow()

    val currentUser: AuthUserSession?
        get() = (_sessionState.value as? AuthSessionState.LoggedIn)?.user

    val isLoggedIn: Boolean
        get() = currentUser != null

    private val tokenMutex = Mutex()
    private val authOpMutex = Mutex()
    private var cachedCsrfToken: String? = null
    private var cachedWatchToken: String? = null

    /**
     * Restores an existing persisted session on startup by validating stored cookies against
     * `action=query&meta=userinfo`. Preserves cookies when offline; clears stale cookies when
     * the server explicitly reports an anonymous session.
     */
    suspend fun restoreSession(forceCheck: Boolean = false): AuthUserSession? {
        if (!forceCheck && !cookieJar.hasCookiesFor(activeHostProvider())) {
            return null
        }
        return try {
            val user = fetchCurrentUserInfo()
            if (user != null) {
                _sessionState.value = AuthSessionState.LoggedIn(user)
                user
            } else {
                invalidateLocalSession()
                null
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Throwable) {
            // Network/offline errors during silent restore must not discard valid local cookies.
            currentUser
        }
    }

    /**
     * Authenticates a THBWiki user via MediaWiki `meta=tokens&type=login` -> `POST action=clientlogin`
     * -> `GET meta=userinfo`. Automatically refreshes and retries once if `badtoken` is returned.
     */
    suspend fun login(
        username: String,
        password: String,
        rememberMe: Boolean = true
    ): Result<AuthUserSession> = authOpMutex.withLock {
        val cleanUsername = username.trim()
        if (cleanUsername.isEmpty()) {
            val msg = "请输入 THBWiki 用户名"
            _sessionState.value = AuthSessionState.Error(message = msg, code = "empty_username")
            return Result.failure(IllegalArgumentException(msg))
        }
        if (password.isEmpty()) {
            val msg = "请输入账号密码"
            _sessionState.value = AuthSessionState.Error(message = msg, code = "empty_password")
            return Result.failure(IllegalArgumentException(msg))
        }

        _sessionState.value = AuthSessionState.LoggingIn(cleanUsername)

        return try {
            val loginResponse = executeClientLoginWithRetry(
                username = cleanUsername,
                password = password,
                rememberMe = rememberMe
            )
            val cl = loginResponse["clientlogin"]?.jsonObject
                ?: throw IOException("登录响应缺少 clientlogin 字段")
            val status = cl["status"]?.jsonPrimitive?.contentOrNull?.uppercase().orEmpty()
            val messageCode = cl["messagecode"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
            val rawMessage = cl["message"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()

            when (status) {
                "PASS" -> {
                    invalidateCachedTokens()
                    val user = fetchCurrentUserInfo()
                        ?: throw IOException("服务器已确认登录，但未能读取用户信息，请重试")
                    _sessionState.value = AuthSessionState.LoggedIn(user)
                    Result.success(user)
                }

                "FAIL" -> {
                    val friendly = formatClientLoginFailure(messageCode, rawMessage)
                    _sessionState.value = AuthSessionState.Error(
                        message = friendly,
                        code = messageCode.ifBlank { "login_failed" }
                    )
                    Result.failure(
                        MediaWikiApiException(
                            code = messageCode.ifBlank { "login_failed" },
                            info = friendly
                        )
                    )
                }

                "UI", "REDIRECT", "RESTART" -> {
                    val detail = cleanMediaWikiMessage(rawMessage)
                    val friendly = if (detail.isNotBlank()) {
                        "该账号需要额外安全验证（如双重验证或网页校验），暂不支持在此直接登录：$detail"
                    } else {
                        "该账号启用了双重验证或其他网页安全校验，请先在网页端确认登录设置。"
                    }
                    _sessionState.value = AuthSessionState.Error(
                        message = friendly,
                        code = status.lowercase()
                    )
                    Result.failure(MediaWikiApiException(code = status.lowercase(), info = friendly))
                }

                else -> {
                    val friendly = "登录返回了未知状态（${status.ifBlank { "empty" }}），请稍后重试。"
                    _sessionState.value = AuthSessionState.Error(message = friendly, code = "unknown_status")
                    Result.failure(IOException(friendly))
                }
            }
        } catch (e: CancellationException) {
            if (_sessionState.value is AuthSessionState.LoggingIn) {
                _sessionState.value = AuthSessionState.LoggedOut
            }
            throw e
        } catch (e: Throwable) {
            val friendly = NetworkErrorFormatter.format(e, "账号登录")
            val message = friendly.toCompactMessage()
            val code = (e as? MediaWikiApiException)?.code
            _sessionState.value = AuthSessionState.Error(message = message, code = code)
            Result.failure(e)
        }
    }

    /**
     * Fetches a fresh login token (`action=query&meta=tokens&type=login`).
     */
    suspend fun fetchLoginToken(): String {
        val root = apiClient.getJson(
            params = mapOf(
                "action" to "query",
                "meta" to "tokens",
                "type" to "login"
            ),
            bypassCache = true
        )
        checkApiError(root)
        val token = root["query"]?.jsonObject
            ?.get("tokens")?.jsonObject
            ?.get("logintoken")?.jsonPrimitive?.contentOrNull
            ?.trim()
            .orEmpty()
        if (token.isBlank()) {
            throw IOException("未能从服务器获取登录令牌（logintoken）")
        }
        return token
    }

    /**
     * Fetches or returns the cached `csrf` token (`action=query&meta=tokens&type=csrf`).
     */
    suspend fun getCsrfToken(forceRefresh: Boolean = false): String = tokenMutex.withLock {
        if (!forceRefresh) {
            cachedCsrfToken?.takeIf { it.isNotBlank() }?.let { return it }
        }
        val root = apiClient.getJson(
            params = mapOf(
                "action" to "query",
                "meta" to "tokens",
                "type" to "csrf"
            ),
            bypassCache = true
        )
        checkApiError(root)
        val token = root["query"]?.jsonObject
            ?.get("tokens")?.jsonObject
            ?.get("csrftoken")?.jsonPrimitive?.contentOrNull
            ?.trim()
            .orEmpty()
        if (token.isBlank()) {
            throw IOException("未能从服务器获取安全令牌（csrf）")
        }
        cachedCsrfToken = token
        token
    }

    /**
     * Executes a CSRF-protected MediaWiki write action with automatic single silent refresh
     * and retry when the server returns `error.code == "badtoken"`.
     */
    suspend fun <T> executeWithCsrfRetry(
        requireAuthenticated: Boolean = true,
        block: suspend (csrfToken: String) -> T
    ): T {
        val initialToken = getCsrfToken(forceRefresh = false)
        if (requireAuthenticated && initialToken == ANONYMOUS_CSRF_TOKEN) {
            invalidateLocalSession()
            throw MediaWikiApiException("notloggedin", "当前登录态已失效，请重新登录")
        }
        return try {
            block(initialToken)
        } catch (e: MediaWikiApiException) {
            when {
                e.code.equals("badtoken", ignoreCase = true) -> {
                    invalidateCsrfToken()
                    val refreshedToken = getCsrfToken(forceRefresh = true)
                    if (requireAuthenticated && refreshedToken == ANONYMOUS_CSRF_TOKEN) {
                        invalidateLocalSession()
                        throw MediaWikiApiException("notloggedin", "当前登录态已失效，请重新登录")
                    }
                    block(refreshedToken)
                }

                e.code.equals("notloggedin", ignoreCase = true) ||
                    e.code.equals("assertuserfailed", ignoreCase = true) -> {
                    invalidateLocalSession()
                    throw e
                }

                else -> throw e
            }
        }
    }

    /**
     * Fetches or returns the cached `watch` token (`action=query&meta=tokens&type=watch`)
     * required by MediaWiki `POST action=watch`.
     */
    suspend fun getWatchToken(forceRefresh: Boolean = false): String = tokenMutex.withLock {
        if (!forceRefresh) {
            cachedWatchToken?.takeIf { it.isNotBlank() }?.let { return it }
        }
        val root = apiClient.getJson(
            params = mapOf(
                "action" to "query",
                "meta" to "tokens",
                "type" to "watch"
            ),
            bypassCache = true
        )
        checkApiError(root)
        val token = root["query"]?.jsonObject
            ?.get("tokens")?.jsonObject
            ?.get("watchtoken")?.jsonPrimitive?.contentOrNull
            ?.trim()
            .orEmpty()
        if (token.isBlank()) {
            throw IOException("未能从服务器获取监视令牌（watchtoken）")
        }
        cachedWatchToken = token
        token
    }

    /**
     * Executes a watch-token-protected MediaWiki action (`action=watch`) with automatic
     * single silent refresh and retry on `error.code == "badtoken"`.
     */
    suspend fun <T> executeWithWatchTokenRetry(
        requireAuthenticated: Boolean = true,
        block: suspend (watchToken: String) -> T
    ): T {
        val initialToken = getWatchToken(forceRefresh = false)
        if (requireAuthenticated && initialToken == ANONYMOUS_CSRF_TOKEN) {
            invalidateLocalSession()
            throw MediaWikiApiException("notloggedin", "当前登录态已失效，请重新登录")
        }
        return try {
            block(initialToken)
        } catch (e: MediaWikiApiException) {
            when {
                e.code.equals("badtoken", ignoreCase = true) -> {
                    invalidateWatchToken()
                    val refreshedToken = getWatchToken(forceRefresh = true)
                    if (requireAuthenticated && refreshedToken == ANONYMOUS_CSRF_TOKEN) {
                        invalidateLocalSession()
                        throw MediaWikiApiException("notloggedin", "当前登录态已失效，请重新登录")
                    }
                    block(refreshedToken)
                }

                e.code.equals("notloggedin", ignoreCase = true) ||
                    e.code.equals("assertuserfailed", ignoreCase = true) -> {
                    invalidateLocalSession()
                    throw e
                }

                else -> throw e
            }
        }
    }

    /**
     * Fetches the authenticated user's profile metadata via `action=query&meta=userinfo`.
     * Returns `null` when the session is anonymous.
     */
    suspend fun fetchCurrentUserInfo(): AuthUserSession? {
        val root = apiClient.getJson(
            params = mapOf(
                "action" to "query",
                "meta" to "userinfo",
                "uiprop" to "groups|editcount|registrationdate|blockinfo"
            ),
            bypassCache = true
        )
        checkApiError(root)
        val info = root["query"]?.jsonObject?.get("userinfo")?.jsonObject ?: return null
        val isAnon = info["anon"]?.jsonPrimitive?.booleanOrNull == true ||
            info["anon"]?.jsonPrimitive?.contentOrNull.equals("true", ignoreCase = true)
        val userId = info["id"]?.jsonPrimitive?.intOrNull ?: 0
        val username = info["name"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
        if (isAnon || userId <= 0 || username.isBlank()) {
            return null
        }
        val editCount = info["editcount"]?.jsonPrimitive?.intOrNull ?: 0
        val groups = (info["groups"] as? JsonArray)
            ?.mapNotNull { it.jsonPrimitive.contentOrNull?.trim()?.takeIf { g -> g.isNotEmpty() } }
            .orEmpty()
        val registrationIso = info["registrationdate"]?.jsonPrimitive?.contentOrNull
            ?.takeIf { it.isNotBlank() }
        val isBlocked = info.containsKey("blockid")
        return AuthUserSession(
            userId = userId,
            username = username,
            editCount = editCount,
            groups = groups,
            registrationIso = registrationIso,
            isBlocked = isBlocked
        )
    }

    /**
     * Signs out remotely via `POST action=logout` (carrying a CSRF token with `badtoken` auto-retry)
     * and unconditionally wipes all encrypted local cookies and in-memory auth state.
     */
    suspend fun logout(): Result<Unit> = authOpMutex.withLock {
        var remoteFailure: Throwable? = null
        try {
            executeWithCsrfRetry(requireAuthenticated = false) { csrfToken ->
                if (csrfToken != ANONYMOUS_CSRF_TOKEN) {
                    val root = apiClient.postFormJson(
                        mapOf(
                            "action" to "logout",
                            "token" to csrfToken
                        )
                    )
                    checkApiError(root)
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            remoteFailure = e
        } finally {
            invalidateLocalSession()
        }
        return if (remoteFailure == null) {
            Result.success(Unit)
        } else {
            // Local session is already wiped cleanly; caller can decide whether to log or show subtle notice.
            Result.failure(remoteFailure)
        }
    }

    /**
     * Clears any transient error banner back to [AuthSessionState.LoggedOut] without affecting
     * an active [AuthSessionState.LoggedIn] session.
     */
    fun clearError() {
        if (_sessionState.value is AuthSessionState.Error) {
            _sessionState.value = AuthSessionState.LoggedOut
        }
    }

    /**
     * Called when an authenticated API endpoint (such as FlowThread posting) reports that
     * the server session is no longer valid.
     */
    suspend fun handleSessionExpired() {
        invalidateLocalSession()
    }

    private suspend fun invalidateCsrfToken() {
        tokenMutex.withLock {
            cachedCsrfToken = null
        }
    }

    private suspend fun invalidateWatchToken() {
        tokenMutex.withLock {
            cachedWatchToken = null
        }
    }

    private suspend fun invalidateCachedTokens() {
        tokenMutex.withLock {
            cachedCsrfToken = null
            cachedWatchToken = null
        }
    }

    private suspend fun invalidateLocalSession() {
        invalidateCachedTokens()
        cookieJar.clearAll()
        _sessionState.value = AuthSessionState.LoggedOut
    }

    private suspend fun executeClientLoginWithRetry(
        username: String,
        password: String,
        rememberMe: Boolean
    ): JsonObject {
        val returnUrl = returnUrlProvider()
        val firstToken = fetchLoginToken()
        return try {
            val root = apiClient.postFormJson(
                buildClientLoginParams(
                    username = username,
                    password = password,
                    loginToken = firstToken,
                    rememberMe = rememberMe,
                    returnUrl = returnUrl
                )
            )
            checkApiError(root)
            root
        } catch (e: MediaWikiApiException) {
            if (!e.code.equals("badtoken", ignoreCase = true)) throw e
            val refreshedToken = fetchLoginToken()
            val retryRoot = apiClient.postFormJson(
                buildClientLoginParams(
                    username = username,
                    password = password,
                    loginToken = refreshedToken,
                    rememberMe = rememberMe,
                    returnUrl = returnUrl
                )
            )
            checkApiError(retryRoot)
            retryRoot
        }
    }

    private fun checkApiError(root: JsonObject) {
        val err = root["error"]?.jsonObject ?: return
        val code = err["code"]?.jsonPrimitive?.contentOrNull.orEmpty()
        val info = err["info"]?.jsonPrimitive?.contentOrNull.orEmpty()
        throw MediaWikiApiException(
            code = code.ifBlank { "api_error" },
            info = info.ifBlank { "服务器返回未知错误" }
        )
    }

    private fun formatClientLoginFailure(messageCode: String, rawMessage: String): String {
        val cleaned = cleanMediaWikiMessage(rawMessage)
        return when (messageCode.lowercase()) {
            "wrongpassword", "wrongpasswordempty", "authmanager-authn-no-primary" ->
                "用户名或密码不正确，请核对后重新输入。"
            "nosuchuser", "nosuchusershort" ->
                "未找到该 THBWiki 用户名，请检查拼写（注意大小写）。"
            "login-throttled", "throttled" ->
                "尝试登录次数过多，请稍候片刻后再试。"
            "userblocked" ->
                "当前账号处于封禁状态，暂无法登录。"
            else -> cleaned.ifBlank { "登录失败，请检查用户名与密码后重试。" }
        }
    }

    private fun cleanMediaWikiMessage(raw: String): String {
        if (raw.isBlank()) return ""
        return raw
            .replace(Regex("<[^>]+>"), "")
            .replace(Regex("""\[\[(?:[^|\]]*\|)?([^\]]+)\]\]"""), "$1")
            .replace(Regex("""'''?"""), "")
            .replace(Regex("\\s+"), " ")
            .trim()
            .take(180)
    }
}
