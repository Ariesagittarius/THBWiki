package cc.thbwiki.reader.data.auth

import cc.thbwiki.reader.data.network.MediaWikiApiException
import cc.thbwiki.reader.data.network.NetworkErrorFormatter
import cc.thbwiki.reader.data.network.ThbWikiApiClient
import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.Closeable
import java.net.InetAddress
import java.net.ServerSocket
import java.net.URLDecoder
import java.security.SecureRandom
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.LinkedBlockingQueue
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Pure JVM unit tests for [AuthRepository] (`clientlogin` success/failure/`badtoken` refresh,
 * CSRF token caching + `badtoken` retry, `logout` cleanup, `restoreSession`) and FlowThread write
 * request construction & execution via a real local loopback HTTP server + real OkHttp pipeline.
 */
class AuthRepositoryAndFlowThreadTest {

    private data class RecordedHttpRequest(
        val method: String,
        val path: String,
        val queryParams: Map<String, String>,
        val formParams: Map<String, String>,
        val headers: Map<String, String>
    )

    private data class QueuedHttpResponse(
        val code: Int = 200,
        val body: String,
        val setCookies: List<String> = emptyList()
    )

    /**
     * Minimal zero-dependency HTTP/1.1 test server running on `127.0.0.1` so OkHttp's full
     * `BridgeInterceptor` -> [PersistentCookieJar] -> `FormBody` pipeline is exercised end-to-end.
     */
    private class LocalLoopbackHttpServer : Closeable {
        private val socket = ServerSocket(0, 50, InetAddress.getLoopbackAddress())
        private val responses = LinkedBlockingQueue<QueuedHttpResponse>()
        val recordedRequests = CopyOnWriteArrayList<RecordedHttpRequest>()
        @Volatile
        private var running = true

        val port: Int get() = socket.localPort
        val apiUrl: String get() = "http://127.0.0.1:$port/api.php"

        private val worker = Thread {
            while (running) {
                val client = try {
                    socket.accept()
                } catch (_: Throwable) {
                    break
                }
                try {
                    client.soTimeout = 5_000
                    val input = BufferedInputStream(client.getInputStream())
                    val reqLine = readAsciiLine(input) ?: continue
                    val parts = reqLine.split(" ")
                    val method = parts.getOrElse(0) { "GET" }
                    val rawTarget = parts.getOrElse(1) { "/" }
                    val path = rawTarget.substringBefore("?")
                    val queryStr = rawTarget.substringAfter("?", "")

                    val headers = linkedMapOf<String, String>()
                    while (true) {
                        val line = readAsciiLine(input) ?: break
                        if (line.isEmpty()) break
                        val colon = line.indexOf(':')
                        if (colon > 0) {
                            val name = line.substring(0, colon).trim().lowercase()
                            val value = line.substring(colon + 1).trim()
                            headers[name] = if (headers.containsKey(name)) "${headers[name]}; $value" else value
                        }
                    }

                    val contentLength = headers["content-length"]?.toIntOrNull() ?: 0
                    val bodyBytes = if (contentLength > 0) {
                        val buf = ByteArray(contentLength)
                        var offset = 0
                        while (offset < contentLength) {
                            val read = input.read(buf, offset, contentLength - offset)
                            if (read < 0) break
                            offset += read
                        }
                        buf
                    } else {
                        ByteArray(0)
                    }
                    val bodyStr = bodyBytes.toString(Charsets.UTF_8)

                    recordedRequests.add(
                        RecordedHttpRequest(
                            method = method,
                            path = path,
                            queryParams = parseFormPairs(queryStr),
                            formParams = if (method == "POST") parseFormPairs(bodyStr) else emptyMap(),
                            headers = headers
                        )
                    )

                    val resp = responses.poll() ?: QueuedHttpResponse(
                        code = 500,
                        body = """{"error":{"code":"unexpected_request","info":"No queued response"}}"""
                    )
                    val payloadBytes = resp.body.toByteArray(Charsets.UTF_8)
                    val out = client.getOutputStream()
                    val headerText = buildString {
                        append("HTTP/1.1 ${resp.code} OK\r\n")
                        append("Content-Type: application/json; charset=utf-8\r\n")
                        append("Content-Length: ${payloadBytes.size}\r\n")
                        append("Connection: close\r\n")
                        resp.setCookies.forEach { sc ->
                            append("Set-Cookie: $sc\r\n")
                        }
                        append("\r\n")
                    }
                    out.write(headerText.toByteArray(Charsets.ISO_8859_1))
                    out.write(payloadBytes)
                    out.flush()
                } catch (_: Throwable) {
                    // Connection closed
                } finally {
                    runCatching { client.close() }
                }
            }
        }.apply {
            isDaemon = true
            start()
        }

        fun enqueue(body: String, code: Int = 200, setCookies: List<String> = emptyList()) {
            responses.add(QueuedHttpResponse(code = code, body = body, setCookies = setCookies))
        }

        override fun close() {
            running = false
            runCatching { socket.close() }
            runCatching { worker.join(500) }
        }

        private fun readAsciiLine(input: BufferedInputStream): String? {
            val out = ByteArrayOutputStream()
            var prev = -1
            while (true) {
                val b = input.read()
                if (b == -1) {
                    return if (out.size() == 0) null else out.toString("ISO-8859-1")
                }
                if (b == '\n'.code) {
                    val bytes = out.toByteArray()
                    val len = if (prev == '\r'.code && bytes.isNotEmpty()) bytes.size - 1 else bytes.size
                    return String(bytes, 0, len, Charsets.ISO_8859_1)
                }
                out.write(b)
                prev = b
            }
        }

        private fun parseFormPairs(raw: String): Map<String, String> {
            if (raw.isBlank()) return emptyMap()
            val map = linkedMapOf<String, String>()
            raw.split('&').forEach { pair ->
                if (pair.isBlank()) return@forEach
                val idx = pair.indexOf('=')
                val k = if (idx >= 0) pair.substring(0, idx) else pair
                val v = if (idx >= 0) pair.substring(idx + 1) else ""
                map[URLDecoder.decode(k, "UTF-8")] = URLDecoder.decode(v, "UTF-8")
            }
            return map
        }
    }

    private class MemoryStorage(var raw: String? = null) : CookieStorage {
        override fun readBlocking(): String? = raw
        override fun writeBlocking(payload: String) {
            raw = payload
        }
        override suspend fun clear() {
            raw = null
        }
    }

    private class AesGcmTestCrypto : CookieCrypto {
        private val key: SecretKey = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()
        private val random = SecureRandom()

        override fun encrypt(plainText: ByteArray): ByteArray {
            val iv = ByteArray(12).also { random.nextBytes(it) }
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(128, iv))
            val enc = cipher.doFinal(plainText)
            return ByteArray(2 + iv.size + enc.size).apply {
                this[0] = 1
                this[1] = iv.size.toByte()
                System.arraycopy(iv, 0, this, 2, iv.size)
                System.arraycopy(enc, 0, this, 2 + iv.size, enc.size)
            }
        }

        override fun decrypt(cipherText: ByteArray): ByteArray {
            val ivLen = cipherText[1].toInt() and 0xFF
            val iv = cipherText.copyOfRange(2, 2 + ivLen)
            val enc = cipherText.copyOfRange(2 + ivLen, cipherText.size)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, iv))
            return cipher.doFinal(enc)
        }
    }

    private fun createHarness(
        server: LocalLoopbackHttpServer,
        storage: MemoryStorage = MemoryStorage()
    ): Triple<AuthRepository, ThbWikiApiClient, PersistentCookieJar> {
        val cookieJar = PersistentCookieJar(
            storage = storage,
            crypto = AesGcmTestCrypto(),
            allowedHosts = setOf("127.0.0.1")
        )
        val okHttp = OkHttpClient.Builder()
            .cookieJar(cookieJar)
            .build()
        val apiClient = ThbWikiApiClient(
            okHttpClient = okHttp,
            apiBaseUrlProvider = { server.apiUrl }
        )
        val authRepo = AuthRepository(
            apiClient = apiClient,
            cookieJar = cookieJar,
            activeHostProvider = { "127.0.0.1" },
            returnUrlProvider = { "https://thwiki.cc/" }
        )
        return Triple(authRepo, apiClient, cookieJar)
    }

    @Test
    fun clientLoginSuccessPersistsEncryptedCookiesAndLoadsUserInfo() = runTest {
        LocalLoopbackHttpServer().use { server ->
            val storage = MemoryStorage()
            val (authRepo, _, cookieJar) = createHarness(server, storage)

            server.enqueue(
                """{"batchcomplete":true,"query":{"tokens":{"logintoken":"login_tok_1+\\"}}}"""
            )
            server.enqueue(
                body = """{"clientlogin":{"status":"PASS","username":"Reimu"}}""",
                setCookies = listOf(
                    "thwikicc_wiki_session=sess_hakurei_123; Path=/; HttpOnly",
                    "thwikicc_wikiUserID=42; Path=/; Max-Age=2592000"
                )
            )
            server.enqueue(
                """
                {
                  "batchcomplete": true,
                  "query": {
                    "userinfo": {
                      "id": 42,
                      "name": "Reimu",
                      "editcount": 256,
                      "registrationdate": "2020-05-01T00:00:00Z",
                      "groups": ["*", "user", "autoconfirmed", "textop"]
                    }
                  }
                }
                """.trimIndent()
            )

            val result = authRepo.login("Reimu", "hakurei_secret_pw", rememberMe = true)
            assertTrue(result.isSuccess)
            val user = result.getOrThrow()
            assertEquals(42, user.userId)
            assertEquals("Reimu", user.username)
            assertEquals(256, user.editCount)
            assertEquals("https://avatar.thbwiki.cc/thwikicc_wiki_42_l.jpg", user.avatarUrl)
            assertTrue(user.badges.any { it.label == "词条管理姬" })

            val state = authRepo.sessionState.value
            assertTrue(state is AuthSessionState.LoggedIn)
            assertEquals("Reimu", (state as AuthSessionState.LoggedIn).user.username)
            assertTrue(cookieJar.hasCookiesFor("127.0.0.1"))

            // Verify persisted payload is encrypted and never stores plaintext password
            assertNotNull(storage.raw)
            assertFalse(storage.raw!!.contains("hakurei_secret_pw"))
            assertFalse(storage.raw!!.contains("sess_hakurei_123"))

            // Verify exact 3-request wire protocol
            assertEquals(3, server.recordedRequests.size)
            val tokenReq = server.recordedRequests[0]
            assertEquals("GET", tokenReq.method)
            assertEquals("tokens", tokenReq.queryParams["meta"])
            assertEquals("login", tokenReq.queryParams["type"])

            val loginReq = server.recordedRequests[1]
            assertEquals("POST", loginReq.method)
            assertEquals("clientlogin", loginReq.formParams["action"])
            assertEquals("Reimu", loginReq.formParams["username"])
            assertEquals("hakurei_secret_pw", loginReq.formParams["password"])
            assertEquals("login_tok_1+\\", loginReq.formParams["logintoken"])
            assertEquals("https://thwiki.cc/", loginReq.formParams["loginreturnurl"])
            assertEquals("1", loginReq.formParams["rememberMe"])

            val userInfoReq = server.recordedRequests[2]
            assertEquals("GET", userInfoReq.method)
            assertEquals("userinfo", userInfoReq.queryParams["meta"])
            assertTrue(userInfoReq.headers["cookie"].orEmpty().contains("thwikicc_wiki_session=sess_hakurei_123"))
        }
    }

    @Test
    fun clientLoginWithRememberMeFalseOmitsRememberMeParameter() = runTest {
        LocalLoopbackHttpServer().use { server ->
            val (authRepo, _, _) = createHarness(server)
            server.enqueue("""{"query":{"tokens":{"logintoken":"tok_a+\\"}}}""")
            server.enqueue(
                body = """{"clientlogin":{"status":"PASS","username":"Marisa"}}""",
                setCookies = listOf("thwikicc_wiki_session=sess_m; Path=/")
            )
            server.enqueue("""{"query":{"userinfo":{"id":7,"name":"Marisa","editcount":12,"groups":["*","user"]}}}""")

            val res = authRepo.login("Marisa", "master_spark", rememberMe = false)
            assertTrue(res.isSuccess)
            val loginReq = server.recordedRequests[1]
            assertFalse(loginReq.formParams.containsKey("rememberMe"))
        }
    }

    @Test
    fun clientLoginFailureTransitionsToErrorState() = runTest {
        LocalLoopbackHttpServer().use { server ->
            val (authRepo, _, _) = createHarness(server)
            server.enqueue("""{"query":{"tokens":{"logintoken":"tok_fail+\\"}}}""")
            server.enqueue("""{"clientlogin":{"status":"FAIL","messagecode":"wrongpassword","message":"Wrong password"}}""")

            val res = authRepo.login("Reimu", "wrong_pw", rememberMe = true)
            assertTrue(res.isFailure)
            assertFalse(authRepo.isLoggedIn)
            val errState = authRepo.sessionState.value as? AuthSessionState.Error
            assertNotNull(errState)
            assertEquals("wrongpassword", errState!!.code)
            assertTrue(errState.message.contains("用户名或密码不正确"))
        }
    }

    @Test
    fun clientLoginAutoRefreshesTokenOnceOnBadToken() = runTest {
        LocalLoopbackHttpServer().use { server ->
            val (authRepo, _, _) = createHarness(server)

            server.enqueue("""{"query":{"tokens":{"logintoken":"stale_tok+\\"}}}""")
            server.enqueue("""{"error":{"code":"badtoken","info":"Invalid login token."}}""")
            server.enqueue("""{"query":{"tokens":{"logintoken":"fresh_tok+\\"}}}""")
            server.enqueue(
                body = """{"clientlogin":{"status":"PASS","username":"Sanae"}}""",
                setCookies = listOf("thwikicc_wiki_session=sess_sanae; Path=/")
            )
            server.enqueue("""{"query":{"userinfo":{"id":108,"name":"Sanae","editcount":9,"groups":["*","user"]}}}""")

            val res = authRepo.login("Sanae", "miracle", rememberMe = true)
            assertTrue(res.isSuccess)
            assertEquals("Sanae", res.getOrThrow().username)
            assertEquals(5, server.recordedRequests.size)
            assertEquals("stale_tok+\\", server.recordedRequests[1].formParams["logintoken"])
            assertEquals("fresh_tok+\\", server.recordedRequests[3].formParams["logintoken"])
        }
    }

    @Test
    fun csrfTokenCachesAndSilentlyRetriesOnceOnBadToken() = runTest {
        LocalLoopbackHttpServer().use { server ->
            val (authRepo, _, _) = createHarness(server)

            server.enqueue("""{"query":{"tokens":{"csrftoken":"csrf_v1+\\"}}}""")
            server.enqueue("""{"query":{"tokens":{"csrftoken":"csrf_v2+\\"}}}""")

            val seenTokens = mutableListOf<String>()
            val outcome = authRepo.executeWithCsrfRetry { token ->
                seenTokens.add(token)
                if (seenTokens.size == 1) {
                    throw MediaWikiApiException("badtoken", "Invalid CSRF token.")
                }
                "ok:$token"
            }

            assertEquals("ok:csrf_v2+\\", outcome)
            assertEquals(listOf("csrf_v1+\\", "csrf_v2+\\"), seenTokens)
            // Subsequent call reuses cached csrf_v2+\ without hitting network
            val cached = authRepo.getCsrfToken()
            assertEquals("csrf_v2+\\", cached)
            assertEquals(2, server.recordedRequests.size)
        }
    }

    @Test
    fun logoutSendsCsrfTokenAndAlwaysClearsLocalSession() = runTest {
        LocalLoopbackHttpServer().use { server ->
            val storage = MemoryStorage()
            val (authRepo, _, cookieJar) = createHarness(server, storage)

            // First establish a logged-in session
            server.enqueue("""{"query":{"tokens":{"logintoken":"lt+\\"}}}""")
            server.enqueue(
                body = """{"clientlogin":{"status":"PASS","username":"Alice"}}""",
                setCookies = listOf("thwikicc_wiki_session=sess_alice; Path=/")
            )
            server.enqueue("""{"query":{"userinfo":{"id":9,"name":"Alice","editcount":3,"groups":["*","user"]}}}""")
            assertTrue(authRepo.login("Alice", "shanghai", rememberMe = true).isSuccess)
            assertTrue(cookieJar.hasCookiesFor("127.0.0.1"))

            // Logout: csrf token + POST action=logout
            server.enqueue("""{"query":{"tokens":{"csrftoken":"csrf_logout+\\"}}}""")
            server.enqueue("""{"batchcomplete":true}""")

            val logoutRes = authRepo.logout()
            assertTrue(logoutRes.isSuccess)
            assertEquals(AuthSessionState.LoggedOut, authRepo.sessionState.value)
            assertFalse(cookieJar.hasCookiesFor("127.0.0.1"))
            assertNull(storage.raw)

            val logoutReq = server.recordedRequests.last()
            assertEquals("POST", logoutReq.method)
            assertEquals("logout", logoutReq.formParams["action"])
            assertEquals("csrf_logout+\\", logoutReq.formParams["token"])
            assertTrue(logoutReq.headers["cookie"].orEmpty().contains("thwikicc_wiki_session=sess_alice"))
        }

        // Verify local session is still wiped even when remote logout fails with HTTP 500
        LocalLoopbackHttpServer().use { server ->
            val storage = MemoryStorage()
            val (authRepo, _, cookieJar) = createHarness(server, storage)

            server.enqueue("""{"query":{"tokens":{"logintoken":"lt2+\\"}}}""")
            server.enqueue(
                body = """{"clientlogin":{"status":"PASS","username":"Youmu"}}""",
                setCookies = listOf("thwikicc_wiki_session=sess_youmu; Path=/")
            )
            server.enqueue("""{"query":{"userinfo":{"id":10,"name":"Youmu","editcount":5,"groups":["*","user"]}}}""")
            assertTrue(authRepo.login("Youmu", "roukanken", rememberMe = true).isSuccess)

            server.enqueue(body = "Server Error", code = 500)
            val logoutRes = authRepo.logout()
            assertTrue(logoutRes.isFailure)
            assertEquals(AuthSessionState.LoggedOut, authRepo.sessionState.value)
            assertFalse(cookieJar.hasCookiesFor("127.0.0.1"))
            assertNull(storage.raw)
        }
    }

    @Test
    fun restoreSessionRecoversValidSessionAndClearsExpiredSession() = runTest {
        LocalLoopbackHttpServer().use { server ->
            val storage = MemoryStorage()
            val (authRepo, _, cookieJar) = createHarness(server, storage)

            // Seed cookies via login
            server.enqueue("""{"query":{"tokens":{"logintoken":"lt3+\\"}}}""")
            server.enqueue(
                body = """{"clientlogin":{"status":"PASS","username":"Patchouli"}}""",
                setCookies = listOf("thwikicc_wiki_session=sess_patchy; Path=/")
            )
            server.enqueue("""{"query":{"userinfo":{"id":15,"name":"Patchouli","editcount":88,"groups":["*","user"]}}}""")
            assertTrue(authRepo.login("Patchouli", "library", rememberMe = true).isSuccess)

            // Restore with valid server session
            server.enqueue("""{"query":{"userinfo":{"id":15,"name":"Patchouli","editcount":90,"groups":["*","user"]}}}""")
            val restored = authRepo.restoreSession(forceCheck = true)
            assertNotNull(restored)
            assertEquals(90, restored!!.editCount)

            // Restore when server reports expired/anonymous session clears cookies cleanly
            server.enqueue("""{"query":{"userinfo":{"id":0,"name":"127.0.0.1","anon":true}}}""")
            val expired = authRepo.restoreSession(forceCheck = true)
            assertNull(expired)
            assertEquals(AuthSessionState.LoggedOut, authRepo.sessionState.value)
            assertFalse(cookieJar.hasCookiesFor("127.0.0.1"))
        }
    }

    @Test
    fun flowThreadBuildPostParamsConstructsExactNewAndReplyPayloads() {
        val topLevel = ThbWikiApiClient.buildFlowThreadPostParams(
            pageId = 12345,
            content = "  幻想乡设定考据很有趣  "
        )
        assertEquals(
            mapOf(
                "action" to "flowthread",
                "type" to "post",
                "pageid" to "12345",
                "content" to "幻想乡设定考据很有趣"
            ),
            topLevel
        )
        assertFalse(topLevel.containsKey("postid"))
        assertFalse(topLevel.containsKey("wikitext"))

        val reply = ThbWikiApiClient.buildFlowThreadPostParams(
            pageId = 12345,
            content = "同意楼上观点",
            parentPostId = "5f9a1b2c3d4e5f6a7b8c9d0e",
            useWikitext = false
        )
        assertEquals("5f9a1b2c3d4e5f6a7b8c9d0e", reply["postid"])
        assertEquals("post", reply["type"])
        assertEquals("12345", reply["pageid"])
        assertEquals("同意楼上观点", reply["content"])
        assertFalse(reply.containsKey("wikitext"))

        val withWikitext = ThbWikiApiClient.buildFlowThreadPostParams(
            pageId = 88,
            content = "[[博丽灵梦]]",
            useWikitext = true
        )
        assertEquals("1", withWikitext["wikitext"])

        // Invalid inputs throw IllegalArgumentException before any network request
        val invalidPage = runCatching {
            ThbWikiApiClient.buildFlowThreadPostParams(pageId = 0, content = "hi")
        }
        assertTrue(invalidPage.exceptionOrNull() is IllegalArgumentException)

        val blankContent = runCatching {
            ThbWikiApiClient.buildFlowThreadPostParams(pageId = 10, content = "   \n\t ")
        }
        assertTrue(blankContent.exceptionOrNull() is IllegalArgumentException)
    }

    @Test
    fun flowThreadPostCommentSendsAuthenticatedPostAndHandlesApiErrors() = runTest {
        LocalLoopbackHttpServer().use { server ->
            val (authRepo, apiClient, _) = createHarness(server)

            // Login first so session cookie is present
            server.enqueue("""{"query":{"tokens":{"logintoken":"lt_ft+\\"}}}""")
            server.enqueue(
                body = """{"clientlogin":{"status":"PASS","username":"Aya"}}""",
                setCookies = listOf("thwikicc_wiki_session=sess_aya_news; Path=/")
            )
            server.enqueue("""{"query":{"userinfo":{"id":77,"name":"Aya","editcount":50,"groups":["*","user"]}}}""")
            assertTrue(authRepo.login("Aya", "bunbunmaru", rememberMe = true).isSuccess)

            // Successful reply post
            server.enqueue("""{"flowthread":""}""")
            apiClient.postFlowThreadComment(
                pageId = 514,
                content = "文文新闻速报测试回复",
                parentPostId = "abc123def456"
            )

            val postReq = server.recordedRequests.last()
            assertEquals("POST", postReq.method)
            assertEquals("flowthread", postReq.formParams["action"])
            assertEquals("post", postReq.formParams["type"])
            assertEquals("514", postReq.formParams["pageid"])
            assertEquals("abc123def456", postReq.formParams["postid"])
            assertEquals("文文新闻速报测试回复", postReq.formParams["content"])
            assertFalse(postReq.formParams.containsKey("wikitext"))
            assertTrue(postReq.headers["cookie"].orEmpty().contains("thwikicc_wiki_session=sess_aya_news"))

            // Server error maps cleanly to MediaWikiApiException + FriendlyRequestError
            server.enqueue("""{"error":{"code":"cantpost","info":"Posting is disabled on this page."}}""")
            val failed = runCatching {
                apiClient.postFlowThreadComment(pageId = 514, content = "尝试发表")
            }
            val apiErr = failed.exceptionOrNull() as? MediaWikiApiException
            assertNotNull(apiErr)
            assertEquals("cantpost", apiErr!!.code)
            val friendly = NetworkErrorFormatter.format(apiErr, "评论")
            assertEquals("当前页面不可评论", friendly.title)
        }
    }
}
