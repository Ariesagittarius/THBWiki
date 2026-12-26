package cc.thbwiki.reader.data.watchlist

import cc.thbwiki.reader.data.auth.AuthRepository
import cc.thbwiki.reader.data.auth.CookieCrypto
import cc.thbwiki.reader.data.auth.CookieStorage
import cc.thbwiki.reader.data.auth.PersistentCookieJar
import cc.thbwiki.reader.data.network.ThbWikiApiClient
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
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

class WatchlistRepositoryTest {

    @Test
    fun parseWatchlistChangesAndRawJsonExtractsFieldsAndContinueTokens() {
        val changesJson = """
            {
              "continue": {
                "wlcontinue": "20261220120000|12345",
                "continue": "-||"
              },
              "query": {
                "watchlist": [
                  {
                    "type": "edit",
                    "ns": 0,
                    "title": "博丽灵梦",
                    "pageid": 100,
                    "revid": 9001,
                    "old_revid": 8999,
                    "user": "Marisa",
                    "userid": 42,
                    "timestamp": "2026-12-25T10:00:00Z",
                    "oldlen": 1200,
                    "newlen": 1350,
                    "comment": "补充设定",
                    "minor": true
                  },
                  {
                    "type": "log",
                    "ns": 0,
                    "title": "雾雨魔理沙",
                    "pageid": 101,
                    "revid": 0,
                    "old_revid": 0,
                    "user": "Sysop",
                    "userid": 1,
                    "timestamp": "2026-12-24T08:00:00Z",
                    "oldlen": 0,
                    "newlen": 0,
                    "logtype": "protect",
                    "logaction": "protect",
                    "comment": "半保护"
                  }
                ]
              }
            }
        """.trimIndent()

        val changesPage = WatchlistRepository.parseWatchlistChangesJson(
            Json.parseToJsonElement(changesJson).jsonObject
        )
        assertEquals("20261220120000|12345", changesPage.nextContinue)
        assertEquals(2, changesPage.items.size)

        val first = changesPage.items[0]
        assertEquals("博丽灵梦", first.title)
        assertEquals(150, first.sizeDiff)
        assertTrue(first.isMinor)
        assertFalse(first.isLogEntry)
        assertTrue(first.canInspectDiff)
        assertNotNull(first.toDiffTarget())
        assertEquals(8999L, first.toDiffTarget()!!.parentId)

        val second = changesPage.items[1]
        assertTrue(second.isLogEntry)
        assertFalse(second.canInspectDiff)
        assertNull(second.toDiffTarget())

        val rawJson = """
            {
              "continue": {
                "wrcontinue": "0|东风谷早苗",
                "continue": "-||"
              },
              "watchlistraw": [
                { "ns": 0, "title": "博丽灵梦", "changed": "2026-12-25T10:00:00Z" },
                { "ns": 512, "title": "歌词:Bad Apple!!", "changed": "2026-12-20T09:30:00Z" }
              ]
            }
        """.trimIndent()

        val rawPage = WatchlistRepository.parseWatchlistRawJson(
            Json.parseToJsonElement(rawJson).jsonObject
        )
        assertEquals("0|东风谷早苗", rawPage.nextContinue)
        assertEquals(2, rawPage.items.size)
        assertEquals("博丽灵梦", rawPage.items[0].title)
        assertEquals(512, rawPage.items[1].namespace)
        assertEquals("2026-12-20T09:30:00Z", rawPage.items[1].changedIso)
    }

    @Test
    fun watchlistFilterClampsRangesAndBuildsShowFlags() {
        val clamped = WatchlistChangesFilter(
            days = 365,
            limit = 9999,
            hideMinor = true,
            hideBots = true,
            mainNamespaceOnly = true
        )
        assertEquals(90, clamped.effectiveDays)
        assertEquals(500, clamped.effectiveLimit)
        assertEquals("!bot|!minor", clamped.wlShowParam)
        assertEquals("2026-09-27T00:00:00Z", clamped.computeWlEndIso(nowMs = 1_798_243_200_000L))
    }

    @Test
    fun watchlistRepositoryExecutesQueriesAndRetriesWatchTokenOnBadToken() = runTest {
        LoopbackWatchServer().use { server ->
            val cookieJar = PersistentCookieJar(
                storage = InMemoryCookieStorage(),
                crypto = TestAesCrypto(),
                allowedHosts = setOf("127.0.0.1")
            )
            val okHttp = OkHttpClient.Builder().cookieJar(cookieJar).build()
            val apiClient = ThbWikiApiClient(okHttpClient = okHttp, apiBaseUrlProvider = { server.apiUrl })
            val authRepo = AuthRepository(
                apiClient = apiClient,
                cookieJar = cookieJar,
                activeHostProvider = { "127.0.0.1" }
            )
            val repo = WatchlistRepository(apiClient = apiClient, authRepository = authRepo)

            // 1. fetchWatchlistChanges
            server.enqueue("""{"query":{"watchlist":[{"type":"edit","ns":0,"title":"红魔馆","pageid":9,"revid":55,"old_revid":54,"user":"Sakuya","userid":9,"timestamp":"2026-12-25T11:00:00Z","oldlen":10,"newlen":20,"comment":"更新"}]}}""")
            val changes = repo.fetchWatchlistChanges(
                WatchlistChangesFilter(days = 14, limit = 100, hideMinor = true)
            )
            assertEquals(1, changes.items.size)
            assertEquals("红魔馆", changes.items.single().title)
            assertEquals("watchlist", server.requests[0].queryParams["list"])
            assertEquals("100", server.requests[0].queryParams["wllimit"])
            assertEquals("!minor", server.requests[0].queryParams["wlshow"])

            // 2. fetchWatchlistRaw with pagination token
            server.enqueue("""{"watchlistraw":[{"ns":0,"title":"红魔馆"}],"continue":{"wrcontinue":"0|白玉楼"}}""")
            val raw = repo.fetchWatchlistRaw(limit = 100, continueToken = "0|红魔馆")
            assertEquals("0|白玉楼", raw.nextContinue)
            assertEquals("watchlistraw", server.requests[1].queryParams["list"])
            assertEquals("0|红魔馆", server.requests[1].queryParams["wrcontinue"])

            // 3. unwatchTitles: watchtoken v1 -> badtoken -> watchtoken v2 -> success
            server.enqueue("""{"query":{"tokens":{"watchtoken":"watch_old+\\"}}}""")
            server.enqueue("""{"error":{"code":"badtoken","info":"Invalid watch token."}}""")
            server.enqueue("""{"query":{"tokens":{"watchtoken":"watch_new+\\"}}}""")
            server.enqueue("""{"watch":[{"title":"红魔馆","unwatched":true},{"title":"白玉楼","unwatched":true}]}""")

            val unwatched = repo.unwatchTitles(listOf("红魔馆", "白玉楼"))
            assertEquals(setOf("红魔馆", "白玉楼"), unwatched)

            // Verify watch token endpoint & form parameters
            assertEquals("watch", server.requests[2].queryParams["type"])
            val firstPost = server.requests[3]
            assertEquals("POST", firstPost.method)
            assertEquals("watch", firstPost.formParams["action"])
            assertEquals("1", firstPost.formParams["unwatch"])
            assertEquals("红魔馆|白玉楼", firstPost.formParams["titles"])
            assertEquals("watch_old+\\", firstPost.formParams["token"])

            val retryPost = server.requests[5]
            assertEquals("watch_new+\\", retryPost.formParams["token"])
            assertEquals("1", retryPost.formParams["unwatch"])

            // 4. watchTitles reuses cached fresh watchtoken (no extra token GET)
            server.enqueue("""{"watch":[{"title":"红魔馆","watched":true}]}""")
            val watched = repo.watchTitles(listOf("红魔馆"))
            assertEquals(setOf("红魔馆"), watched)
            assertEquals(true, repo.watchedStates.value["红魔馆"])
            val rewatchPost = server.requests[6]
            assertEquals("watch", rewatchPost.formParams["action"])
            assertNull(rewatchPost.formParams["unwatch"])
            assertEquals("watch_new+\\", rewatchPost.formParams["token"])

            // 5. fetchWatchStatus parses inprop=watched & syncs reactive watchedStates
            server.enqueue("""{"query":{"pages":[{"pageid":9,"ns":0,"title":"Punishment And Girls","watched":true}]}}""")
            val isWatched = repo.fetchWatchStatus("Punishment_And_Girls")
            assertEquals(true, isWatched)
            assertEquals(true, repo.watchedStates.value["Punishment And Girls"])
            assertEquals("watched", server.requests[7].queryParams["inprop"])
        }
    }

    // --- Minimal loopback HTTP server helpers ---

    private data class RecordedRequest(
        val method: String,
        val queryParams: Map<String, String>,
        val formParams: Map<String, String>
    )

    private class LoopbackWatchServer : Closeable {
        private val socket = ServerSocket(0, 50, InetAddress.getLoopbackAddress())
        private val responses = LinkedBlockingQueue<String>()
        val requests = CopyOnWriteArrayList<RecordedRequest>()
        @Volatile
        private var running = true

        val apiUrl: String get() = "http://127.0.0.1:${socket.localPort}/api.php"

        private val thread = Thread {
            while (running) {
                val client = try {
                    socket.accept()
                } catch (_: Throwable) {
                    break
                }
                try {
                    client.soTimeout = 5_000
                    val input = BufferedInputStream(client.getInputStream())
                    val reqLine = readLineAscii(input) ?: continue
                    val parts = reqLine.split(" ")
                    val method = parts.getOrElse(0) { "GET" }
                    val rawTarget = parts.getOrElse(1) { "/" }
                    val queryStr = rawTarget.substringAfter("?", "")

                    var contentLength = 0
                    while (true) {
                        val line = readLineAscii(input) ?: break
                        if (line.isEmpty()) break
                        if (line.startsWith("Content-Length:", ignoreCase = true)) {
                            contentLength = line.substringAfter(":").trim().toIntOrNull() ?: 0
                        }
                    }
                    val bodyBytes = ByteArray(contentLength)
                    var offset = 0
                    while (offset < contentLength) {
                        val r = input.read(bodyBytes, offset, contentLength - offset)
                        if (r < 0) break
                        offset += r
                    }
                    val bodyStr = bodyBytes.toString(Charsets.UTF_8)
                    requests += RecordedRequest(
                        method = method,
                        queryParams = parseForm(queryStr),
                        formParams = if (method == "POST") parseForm(bodyStr) else emptyMap()
                    )

                    val respBody = responses.poll() ?: """{"error":{"code":"unexpected","info":"No queued response"}}"""
                    val payload = respBody.toByteArray(Charsets.UTF_8)
                    val out = client.getOutputStream()
                    val header = "HTTP/1.1 200 OK\r\nContent-Type: application/json; charset=utf-8\r\nContent-Length: ${payload.size}\r\nConnection: close\r\n\r\n"
                    out.write(header.toByteArray(Charsets.ISO_8859_1))
                    out.write(payload)
                    out.flush()
                } catch (_: Throwable) {
                    // ignore
                } finally {
                    runCatching { client.close() }
                }
            }
        }.apply {
            isDaemon = true
            start()
        }

        fun enqueue(body: String) {
            responses.add(body)
        }

        override fun close() {
            running = false
            runCatching { socket.close() }
            runCatching { thread.join(500) }
        }

        private fun readLineAscii(input: BufferedInputStream): String? {
            val out = ByteArrayOutputStream()
            var prev = -1
            while (true) {
                val b = input.read()
                if (b == -1) return if (out.size() == 0) null else out.toString("ISO-8859-1")
                if (b == '\n'.code) {
                    val arr = out.toByteArray()
                    val len = if (prev == '\r'.code && arr.isNotEmpty()) arr.size - 1 else arr.size
                    return String(arr, 0, len, Charsets.ISO_8859_1)
                }
                out.write(b)
                prev = b
            }
        }

        private fun parseForm(raw: String): Map<String, String> {
            if (raw.isBlank()) return emptyMap()
            val map = linkedMapOf<String, String>()
            raw.split('&').forEach { pair ->
                if (pair.isBlank()) return@forEach
                val eq = pair.indexOf('=')
                val k = if (eq >= 0) pair.substring(0, eq) else pair
                val v = if (eq >= 0) pair.substring(eq + 1) else ""
                map[URLDecoder.decode(k, "UTF-8")] = URLDecoder.decode(v, "UTF-8")
            }
            return map
        }
    }

    private class InMemoryCookieStorage : CookieStorage {
        private var raw: String? = null
        override fun readBlocking(): String? = raw
        override fun writeBlocking(payload: String) { raw = payload }
        override suspend fun clear() { raw = null }
    }

    private class TestAesCrypto : CookieCrypto {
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
}
