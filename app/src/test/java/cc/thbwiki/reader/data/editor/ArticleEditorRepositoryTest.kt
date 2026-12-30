package cc.thbwiki.reader.data.editor

import cc.thbwiki.reader.data.auth.AuthRepository
import cc.thbwiki.reader.data.auth.CookieCrypto
import cc.thbwiki.reader.data.auth.CookieStorage
import cc.thbwiki.reader.data.auth.PersistentCookieJar
import cc.thbwiki.reader.data.model.WikiBlock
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
 * Pure JVM unit tests for [ArticleEditorRepository] covering:
 * - Full-page vs section Wikitext fetch parameter construction & response parsing
 * - Native `POST action=parse` live preview parameter construction & AST conversion
 * - Safe `POST action=edit` parameter construction (full-page vs section, minor, timestamps, captcha)
 * - Automatic `badtoken` CSRF refresh & single retry
 * - `ConfirmEdit` / `QuestyCaptcha` challenge parsing & resubmission with answer
 * - `editconflict`, `AbuseFilter` (warning & disallow), `SpamBlacklist`, and session expiry
 * - Local draft cleanup on success vs strict preservation on failure/conflict/captcha
 *
 * Strictly zero external network calls — all HTTP tests execute against an ephemeral
 * `127.0.0.1` loopback server.
 */
class ArticleEditorRepositoryTest {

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

    private class LocalLoopbackHttpServer : Closeable {
        private val socket = ServerSocket(0, 50, InetAddress.getLoopbackAddress())
        private val responses = LinkedBlockingQueue<QueuedHttpResponse>()
        val recordedRequests = CopyOnWriteArrayList<RecordedHttpRequest>()

        @Volatile
        private var running = true

        val apiUrl: String get() = "http://127.0.0.1:${socket.localPort}/api.php"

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
                        resp.setCookies.forEach { sc -> append("Set-Cookie: $sc\r\n") }
                        append("\r\n")
                    }
                    out.write(headerText.toByteArray(Charsets.ISO_8859_1))
                    out.write(payloadBytes)
                    out.flush()
                } catch (_: Throwable) {
                    // Closed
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
        draftStore: InMemoryEditorDraftStore = InMemoryEditorDraftStore()
    ): Triple<ArticleEditorRepository, AuthRepository, InMemoryEditorDraftStore> {
        val cookieJar = PersistentCookieJar(
            storage = MemoryStorage(),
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
        val editorRepo = ArticleEditorRepository(
            apiClient = apiClient,
            authRepository = authRepo,
            draftStore = draftStore
        )
        return Triple(editorRepo, authRepo, draftStore)
    }

    @Test
    fun buildFetchPreviewAndEditParamsConstructExactPayloadsForFullPageAndSection() {
        // 1. Fetch full page vs section
        val fullFetch = ArticleEditorRepository.buildFetchWikitextParams("沙盒", section = null)
        assertEquals("query", fullFetch["action"])
        assertEquals("沙盒", fullFetch["titles"])
        assertEquals("revisions", fullFetch["prop"])
        assertEquals("content|timestamp|ids", fullFetch["rvprop"])
        assertEquals("main", fullFetch["rvslots"])
        assertEquals("1", fullFetch["curtimestamp"])
        assertFalse(fullFetch.containsKey("rvsection"))

        val secFetch = ArticleEditorRepository.buildFetchWikitextParams("博丽灵梦", section = "3")
        assertEquals("3", secFetch["rvsection"])

        val leadFetch = ArticleEditorRepository.buildFetchWikitextParams("博丽灵梦", section = "0")
        assertEquals("0", leadFetch["rvsection"])

        // 2. Live preview parse params (Wave 2: pst=1, preview=1, full diagnostics props)
        val preview = ArticleEditorRepository.buildPreviewParseParams("沙盒", "== 测试 ==\n[[博丽灵梦]]")
        assertEquals("parse", preview["action"])
        assertEquals("沙盒", preview["title"])
        assertEquals("== 测试 ==\n[[博丽灵梦]]", preview["text"])
        assertEquals("1", preview["pst"])
        assertEquals("1", preview["preview"])
        assertEquals("text|sections|categories|links|limitreportdata", preview["prop"])
        assertEquals("1", preview["disableeditsection"])
        assertFalse(preview.containsKey("disablelimitreport"))
        assertEquals("wikitext", preview["contentmodel"])

        // 3. Submit edit full-page vs section + minor + captcha
        val fullEdit = ArticleEditorRepository.buildEditParams(
            title = "沙盒",
            text = "整页内容",
            token = "csrf_abc+\\",
            summary = "更新沙盒测试",
            minor = false,
            section = null,
            baseTimestamp = "2026-12-24T10:00:00Z",
            startTimestamp = "2026-12-24T10:05:00Z"
        )
        assertEquals("edit", fullEdit["action"])
        assertEquals("沙盒", fullEdit["title"])
        assertEquals("整页内容", fullEdit["text"])
        assertEquals("更新沙盒测试", fullEdit["summary"])
        assertEquals("1", fullEdit["notminor"])
        assertFalse(fullEdit.containsKey("minor"))
        assertFalse(fullEdit.containsKey("section"))
        assertEquals("2026-12-24T10:00:00Z", fullEdit["basetimestamp"])
        assertEquals("2026-12-24T10:05:00Z", fullEdit["starttimestamp"])
        assertEquals("user", fullEdit["assert"])
        assertEquals("1", fullEdit["errorsuselocal"])
        assertEquals("zh-hans", fullEdit["errorlang"])
        assertEquals("csrf_abc+\\", fullEdit["token"])
        assertFalse(fullEdit.containsKey("captchaid"))

        val sectionMinorCaptchaEdit = ArticleEditorRepository.buildEditParams(
            title = "沙盒",
            text = "== 二节 ==\n修改",
            token = "csrf_xyz+\\",
            summary = "修正错别字",
            minor = true,
            section = "2",
            baseTimestamp = "2026-12-24T10:00:00Z",
            startTimestamp = "2026-12-24T10:06:00Z",
            captchaAnswer = EditorCaptchaAnswer(id = "cap_99", word = "ZUN")
        )
        assertEquals("1", sectionMinorCaptchaEdit["minor"])
        assertFalse(sectionMinorCaptchaEdit.containsKey("notminor"))
        assertEquals("2", sectionMinorCaptchaEdit["section"])
        assertEquals("cap_99", sectionMinorCaptchaEdit["captchaid"])
        assertEquals("ZUN", sectionMinorCaptchaEdit["captchaword"])
    }

    @Test
    fun loadEditableWikitextSupportsFullPageSectionAndMissingPage() = runTest {
        LocalLoopbackHttpServer().use { server ->
            val (editorRepo, _, _) = createHarness(server)

            // Full page
            server.enqueue(
                """
                {
                  "curtimestamp": "2026-12-24T12:00:00Z",
                  "query": {
                    "pages": [
                      {
                        "pageid": 888,
                        "title": "THBWiki:沙盒",
                        "revisions": [
                          {
                            "revid": 99001,
                            "timestamp": "2026-12-23T08:30:00Z",
                            "slots": {
                              "main": {
                                "content": "欢迎来到'''沙盒'''\n== 第一节 ==\n测试文本"
                              }
                            }
                          }
                        ]
                      }
                    ]
                  }
                }
                """.trimIndent()
            )
            val full = editorRepo.loadEditableWikitext(title = "沙盒", section = null)
            assertEquals("THBWiki:沙盒", full.title)
            assertEquals(888, full.pageId)
            assertEquals(99001L, full.revId)
            assertNull(full.section)
            assertEquals("2026-12-23T08:30:00Z", full.baseTimestamp)
            assertEquals("2026-12-24T12:00:00Z", full.startTimestamp)
            assertTrue(full.wikitext.contains("欢迎来到'''沙盒'''"))
            assertFalse(full.isNewPage)
            assertNull(server.recordedRequests[0].queryParams["rvsection"])

            // Section-scoped fetch
            server.enqueue(
                """
                {
                  "curtimestamp": "2026-12-24T12:01:00Z",
                  "query": {
                    "pages": [
                      {
                        "pageid": 888,
                        "title": "THBWiki:沙盒",
                        "revisions": [
                          {
                            "revid": 99001,
                            "timestamp": "2026-12-23T08:30:00Z",
                            "slots": {
                              "main": {
                                "content": "== 第一节 ==\n测试文本"
                              }
                            }
                          }
                        ]
                      }
                    ]
                  }
                }
                """.trimIndent()
            )
            val sec = editorRepo.loadEditableWikitext(title = "THBWiki:沙盒", section = "1", sectionTitle = "第一节")
            assertEquals("1", sec.section)
            assertEquals("第一节", sec.sectionTitle)
            assertEquals("== 第一节 ==\n测试文本", sec.wikitext)
            assertEquals("1", server.recordedRequests[1].queryParams["rvsection"])

            // Missing new page
            server.enqueue(
                """
                {
                  "curtimestamp": "2026-12-24T12:02:00Z",
                  "query": {
                    "pages": [
                      {
                        "title": "沙盒/新建测试",
                        "missing": true
                      }
                    ]
                  }
                }
                """.trimIndent()
            )
            val missing = editorRepo.loadEditableWikitext(title = "沙盒/新建测试", section = null)
            assertTrue(missing.isNewPage)
            assertEquals("", missing.wikitext)
            assertNull(missing.baseTimestamp)
            assertEquals("2026-12-24T12:02:00Z", missing.startTimestamp)
        }
    }

    @Test
    fun previewWikitextPostsParseAndConvertsHtmlToNativeWikiBlocks() = runTest {
        LocalLoopbackHttpServer().use { server ->
            val (editorRepo, _, _) = createHarness(server)

            server.enqueue(
                """
                {
                  "parse": {
                    "title": "沙盒",
                    "text": "<div class=\"mw-parser-output\"><h2><span class=\"mw-headline\" id=\"测试\">测试标题</span></h2><p>欢迎访问<a href=\"/博丽灵梦\" title=\"博丽灵梦\">博丽灵梦</a>。</p></div>"
                  }
                }
                """.trimIndent()
            )

            val preview = editorRepo.previewWikitext("沙盒", "== 测试标题 ==\n欢迎访问[[博丽灵梦]]。")
            assertEquals(1, server.recordedRequests.size)
            val req = server.recordedRequests[0]
            assertEquals("POST", req.method)
            assertEquals("parse", req.formParams["action"])
            assertEquals("1", req.formParams["pst"])
            assertEquals("1", req.formParams["disableeditsection"])
            assertTrue(preview.blocks.any { it is WikiBlock.Heading && it.text == "测试标题" })
            assertTrue(preview.blocks.any { it is WikiBlock.Paragraph })
        }
    }

    @Test
    fun submitEditAutoRefreshesCsrfOnBadTokenAndClearsTargetDraftOnSuccess() = runTest {
        LocalLoopbackHttpServer().use { server ->
            val (editorRepo, _, draftStore) = createHarness(server)

            // Seed drafts for both section 1 and full page to verify targeted cleanup
            draftStore.saveDraft(EditorDraftRecord(title = "沙盒", section = "1", wikitext = "本地修改节1"))
            draftStore.saveDraft(EditorDraftRecord(title = "沙盒", section = null, wikitext = "本地整页草稿"))

            // 1. Initial CSRF token -> stale
            server.enqueue("""{"query":{"tokens":{"csrftoken":"stale_csrf+\\"}}}""")
            // 2. First POST action=edit returns badtoken
            server.enqueue("""{"error":{"code":"badtoken","info":"Invalid CSRF token."}}""")
            // 3. Refreshed CSRF token
            server.enqueue("""{"query":{"tokens":{"csrftoken":"fresh_csrf+\\"}}}""")
            // 4. Retry POST action=edit succeeds
            server.enqueue(
                """
                {
                  "edit": {
                    "result": "Success",
                    "pageid": 888,
                    "title": "沙盒",
                    "oldrevid": 100,
                    "newrevid": 101,
                    "newtimestamp": "2026-12-24T13:00:00Z"
                  }
                }
                """.trimIndent()
            )

            val outcome = editorRepo.submitEdit(
                title = "沙盒",
                text = "本地修改节1",
                summary = "修正错别字",
                minor = true,
                section = "1",
                baseTimestamp = "2026-12-24T12:00:00Z",
                startTimestamp = "2026-12-24T12:55:00Z"
            )

            assertTrue(outcome is EditSubmitOutcome.Success)
            val success = outcome as EditSubmitOutcome.Success
            assertEquals(101L, success.newRevId)
            assertFalse(success.noChange)

            // Verify 4 wire requests: csrf1 -> edit(stale) -> csrf2 -> edit(fresh)
            assertEquals(4, server.recordedRequests.size)
            assertEquals("stale_csrf+\\", server.recordedRequests[1].formParams["token"])
            assertEquals("fresh_csrf+\\", server.recordedRequests[3].formParams["token"])
            assertEquals("1", server.recordedRequests[3].formParams["section"])
            assertEquals("1", server.recordedRequests[3].formParams["minor"])

            // Section 1 draft removed, full-page draft intact
            assertNull(draftStore.loadDraft("沙盒", "1"))
            assertNotNull(draftStore.loadDraft("沙盒", null))
        }
    }

    @Test
    fun submitEditParsesQuestyCaptchaAndSucceedsOnResubmitWithAnswer() = runTest {
        LocalLoopbackHttpServer().use { server ->
            val (editorRepo, _, draftStore) = createHarness(server)
            draftStore.saveDraft(EditorDraftRecord(title = "沙盒", section = null, wikitext = "新增外部链接"))

            server.enqueue("""{"query":{"tokens":{"csrftoken":"csrf_cap+\\"}}}""")
            server.enqueue(
                """
                {
                  "edit": {
                    "result": "Failure",
                    "captcha": {
                      "type": "question",
                      "mime": "text/plain",
                      "id": "987654321",
                      "question": "东方Project的原作者笔名是？（三个英文字母）"
                    }
                  }
                }
                """.trimIndent()
            )

            val first = editorRepo.submitEdit(
                title = "沙盒",
                text = "新增外部链接",
                summary = "补充外链",
                minor = false,
                baseTimestamp = "2026-12-24T12:00:00Z",
                startTimestamp = "2026-12-24T12:10:00Z"
            )
            assertTrue(first is EditSubmitOutcome.CaptchaRequired)
            val challenge = (first as EditSubmitOutcome.CaptchaRequired).challenge
            assertEquals("987654321", challenge.id)
            assertEquals("question", challenge.type)
            assertTrue(challenge.question.contains("东方Project"))
            // Draft must NOT be deleted when CAPTCHA is requested
            assertNotNull(draftStore.loadDraft("沙盒", null))

            // Resubmit with QuestyCaptcha answer (reuses cached CSRF token!)
            server.enqueue(
                """
                {
                  "edit": {
                    "result": "Success",
                    "pageid": 888,
                    "title": "沙盒",
                    "oldrevid": 200,
                    "newrevid": 201
                  }
                }
                """.trimIndent()
            )
            val second = editorRepo.submitEdit(
                title = "沙盒",
                text = "新增外部链接",
                summary = "补充外链",
                minor = false,
                baseTimestamp = "2026-12-24T12:00:00Z",
                startTimestamp = "2026-12-24T12:10:00Z",
                captchaAnswer = EditorCaptchaAnswer(id = challenge.id, word = "ZUN")
            )
            assertTrue(second is EditSubmitOutcome.Success)
            val retryReq = server.recordedRequests.last()
            assertEquals("987654321", retryReq.formParams["captchaid"])
            assertEquals("ZUN", retryReq.formParams["captchaword"])
            assertNull(draftStore.loadDraft("沙盒", null))
        }
    }

    @Test
    fun submitEditParsesEditConflictAbuseFilterAndSpamBlacklistPreservingDraft() = runTest {
        LocalLoopbackHttpServer().use { server ->
            val (editorRepo, _, draftStore) = createHarness(server)
            draftStore.saveDraft(EditorDraftRecord(title = "沙盒", section = null, wikitext = "重要未保存草稿"))

            server.enqueue("""{"query":{"tokens":{"csrftoken":"csrf_err+\\"}}}""")

            // 1. Edit conflict
            server.enqueue("""{"error":{"code":"editconflict","info":"Edit conflict."}}""")
            val conflict = editorRepo.submitEdit(
                title = "沙盒",
                text = "重要未保存草稿",
                summary = "冲突测试",
                minor = false,
                baseTimestamp = "2026-12-20T00:00:00Z",
                startTimestamp = "2026-12-24T12:00:00Z"
            )
            assertTrue(conflict is EditSubmitOutcome.EditConflict)
            assertTrue((conflict as EditSubmitOutcome.EditConflict).message.contains("编辑冲突"))
            assertNotNull(draftStore.loadDraft("沙盒", null))

            // 2. AbuseFilter warning (recoverable on second submit)
            server.enqueue(
                """
                {
                  "edit": {
                    "result": "Failure",
                    "code": "abusefilter-warning-15",
                    "warning": "<p>检测到<b>大段清空</b>，请确认无误后再次提交。</p>",
                    "abusefilter": {
                      "id": "15",
                      "description": "清空页面提醒",
                      "actions": ["warn"]
                    }
                  }
                }
                """.trimIndent()
            )
            val afWarn = editorRepo.submitEdit(
                title = "沙盒",
                text = "重要未保存草稿",
                summary = "过滤器测试",
                minor = false
            )
            assertTrue(afWarn is EditSubmitOutcome.BlockedByAbuseFilter)
            val afWarnObj = afWarn as EditSubmitOutcome.BlockedByAbuseFilter
            assertEquals("15", afWarnObj.filterId)
            assertEquals("清空页面提醒", afWarnObj.description)
            assertTrue(afWarnObj.isWarningOnly)
            assertTrue(afWarnObj.warningMessage.contains("大段清空"))
            assertNotNull(draftStore.loadDraft("沙盒", null))

            // 3. AbuseFilter hard disallow
            server.enqueue(
                """
                {
                  "edit": {
                    "result": "Failure",
                    "code": "abusefilter-disallowed",
                    "info": "Hit AbuseFilter: 禁止破坏",
                    "abusefilter": {
                      "id": "42",
                      "description": "禁止破坏",
                      "actions": ["disallow"]
                    }
                  }
                }
                """.trimIndent()
            )
            val afDisallow = editorRepo.submitEdit(
                title = "沙盒",
                text = "重要未保存草稿",
                summary = "拦截测试",
                minor = false
            )
            assertTrue(afDisallow is EditSubmitOutcome.BlockedByAbuseFilter)
            assertFalse((afDisallow as EditSubmitOutcome.BlockedByAbuseFilter).isWarningOnly)

            // 4. SpamBlacklist
            server.enqueue(
                """
                {
                  "edit": {
                    "result": "Failure",
                    "spamblacklist": "spam.bad-example.invalid"
                  }
                }
                """.trimIndent()
            )
            val spam = editorRepo.submitEdit(
                title = "沙盒",
                text = "http://spam.bad-example.invalid",
                summary = "外链测试",
                minor = false
            )
            assertTrue(spam is EditSubmitOutcome.BlockedBySpamBlacklist)
            assertEquals(
                listOf("spam.bad-example.invalid"),
                (spam as EditSubmitOutcome.BlockedBySpamBlacklist).matchedEntries
            )
            assertNotNull(draftStore.loadDraft("沙盒", null))
        }
    }

    @Test
    fun localizedAbuseFilterHtmlPreservesMultilineStructureAndCodeBlocks() = runTest {
        LocalLoopbackHttpServer().use { server ->
            val (editorRepo, _, _) = createHarness(server)
            server.enqueue("""{"query":{"tokens":{"csrftoken":"csrf_local+\\"}}}""")
            server.enqueue(
                """
                {
                  "edit": {
                    "result": "Failure",
                    "code": "abusefilter-disallowed",
                    "warning": "<div class=\"plainlinks\"><p>请勿直接在正文中调用 <code>{{首发展会}}</code> 模板。</p><ul><li>同人专辑请改用信息框参数 <code>|首发日期=</code></li><li>正确示例：<pre>{{同人专辑信息\n|首发日期=2026-05-05\n}}</pre></li></ul></div>",
                    "info": "Hit AbuseFilter: 阻止直接使用首发展会模板",
                    "abusefilter": {
                      "id": "8",
                      "description": "阻止直接使用首发展会模板",
                      "actions": ["disallow"]
                    }
                  }
                }
                """.trimIndent()
            )

            val outcome = editorRepo.submitEdit(
                title = "沙盒",
                text = "{{首发展会|例大祭}}",
                summary = "测试本地化报错",
                minor = false
            )
            val req = server.recordedRequests.last()
            assertEquals("1", req.formParams["errorsuselocal"])
            assertEquals("zh-hans", req.formParams["errorlang"])

            assertTrue(outcome is EditSubmitOutcome.BlockedByAbuseFilter)
            val blocked = outcome as EditSubmitOutcome.BlockedByAbuseFilter
            assertEquals("8", blocked.filterId)
            assertEquals("阻止直接使用首发展会模板", blocked.description)
            assertFalse(blocked.isWarningOnly)
            assertTrue("Must preserve inline code snippet", blocked.warningMessage.contains("`{{首发展会}}`"))
            assertTrue("Must preserve bulleted list items", blocked.warningMessage.contains("• 同人专辑请改用信息框参数"))
            assertTrue(
                "Must preserve multiline <pre> example formatting",
                blocked.warningMessage.contains("{{同人专辑信息\n|首发日期=2026-05-05\n}}")
            )
            assertTrue("Must preserve line breaks", blocked.warningMessage.contains("\n"))

            // Fallback when server returns unlocalized raw message key `<abusefilter-...>`
            server.enqueue(
                """
                {
                  "edit": {
                    "result": "Failure",
                    "code": "abusefilter-disallowed",
                    "warning": "<abusefilter-disallowed-direct-use-first-release-template>",
                    "info": "Hit AbuseFilter: 阻止直接使用首发展会模板",
                    "abusefilter": {
                      "id": "8",
                      "description": "阻止直接使用首发展会模板",
                      "actions": ["disallow"]
                    }
                  }
                }
                """.trimIndent()
            )
            val fallbackOutcome = editorRepo.submitEdit(
                title = "沙盒",
                text = "{{首发展会|例大祭}}",
                summary = "测试回退",
                minor = false
            )
            val fallbackBlocked = fallbackOutcome as EditSubmitOutcome.BlockedByAbuseFilter
            assertTrue(fallbackBlocked.warningMessage.contains("阻止直接使用首发展会模板"))
        }
    }

    @Test
    fun buildEditParamsForCreateOnlyEmitsCreateOnlyOmitsBaseTimestampAndDisablesMinor() {
        val params = ArticleEditorRepository.buildEditParams(
            title = "用户:TestUser/沙盒",
            text = "{{用户沙盒}}\n新页面内容",
            token = "csrf_create+\\",
            summary = "创建页面",
            minor = true,
            section = "1",
            baseTimestamp = "2026-01-01T00:00:00Z",
            startTimestamp = "2026-01-01T00:05:00Z",
            createOnly = true
        )
        assertEquals("1", params["createonly"])
        assertEquals("1", params["notminor"])
        assertNull("minor must not be sent when creating a new page", params["minor"])
        assertNull("basetimestamp must be omitted when createOnly=true", params["basetimestamp"])
        assertNull("section must be omitted when createOnly=true", params["section"])
        assertEquals("2026-01-01T00:05:00Z", params["starttimestamp"])
        assertEquals("创建页面", params["summary"])
    }

    @Test
    fun submitEditWithCreateOnlyHandlesArticleExistsPreservesDraftAndMapsProtectedTitle() = runTest {
        LocalLoopbackHttpServer().use { server ->
            val draftStore = InMemoryEditorDraftStore()
            val (editorRepo, _, _) = createHarness(server, draftStore = draftStore)
            val draftTitle = "用户:Alice/沙盒"
            draftStore.saveDraft(
                EditorDraftRecord(
                    title = draftTitle,
                    section = null,
                    wikitext = "我的新建草稿内容",
                    summary = "创建页面",
                    savedAtMs = 1_700_000_000_000L
                )
            )

            server.enqueue("""{"query":{"tokens":{"csrftoken":"csrf_create+\\"}}}""")
            server.enqueue(
                """
                {
                  "error": {
                    "code": "articleexists",
                    "info": "The article you tried to create has been created already."
                  }
                }
                """.trimIndent()
            )

            val outcome = editorRepo.submitEdit(
                title = draftTitle,
                text = "我的新建草稿内容",
                summary = "创建页面",
                minor = true,
                startTimestamp = "2026-12-27T12:00:00Z",
                createOnly = true
            )

            val editReq = server.recordedRequests.last()
            assertEquals("1", editReq.formParams["createonly"])
            assertEquals("1", editReq.formParams["notminor"])
            assertNull(editReq.formParams["basetimestamp"])

            assertTrue("Expected ArticleAlreadyExists, got $outcome", outcome is EditSubmitOutcome.ArticleAlreadyExists)
            val exists = outcome as EditSubmitOutcome.ArticleAlreadyExists
            assertEquals(draftTitle, exists.title)
            assertTrue(exists.message.contains("抢先创建"))

            val preserved = draftStore.loadDraft(draftTitle, null)
            assertNotNull("Local draft MUST remain preserved on articleexists conflict", preserved)
            assertEquals("我的新建草稿内容", preserved?.wikitext)

            // Also verify `protectedtitle` & `cantcreate` friendly mapping
            server.enqueue("""{"error":{"code":"protectedtitle","info":"This title has been protected from creation."}}""")
            val protOutcome = editorRepo.submitEdit(
                title = draftTitle,
                text = "测试内容",
                summary = "创建页面",
                minor = false,
                createOnly = true
            )
            assertTrue(protOutcome is EditSubmitOutcome.Failure)
            assertEquals("protectedtitle", (protOutcome as EditSubmitOutcome.Failure).code)
            assertTrue(protOutcome.message.contains("创建保护"))
        }
    }
}
