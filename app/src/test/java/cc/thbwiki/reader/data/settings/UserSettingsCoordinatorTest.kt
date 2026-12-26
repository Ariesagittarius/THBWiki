package cc.thbwiki.reader.data.settings

import cc.thbwiki.reader.data.auth.AuthRepository
import cc.thbwiki.reader.data.auth.AuthSessionState
import cc.thbwiki.reader.data.auth.AuthUserSession
import cc.thbwiki.reader.data.auth.CookieCrypto
import cc.thbwiki.reader.data.auth.CookieStorage
import cc.thbwiki.reader.data.auth.PersistentCookieJar
import cc.thbwiki.reader.data.network.ThbWikiApiClient
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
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
import java.io.IOException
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

class UserSettingsCoordinatorTest {

    private class FakePreferencesGateway(
        var fetchHandler: suspend () -> Map<String, String?> = { emptyMap() },
        var updateHandler: suspend (Map<String, String?>) -> Unit = {}
    ) : WikiAccountPreferencesGateway {
        var fetchCount = 0
        val submittedBatches = mutableListOf<Map<String, String?>>()

        override suspend fun fetchUserOptions(): Map<String, String?> {
            fetchCount += 1
            return fetchHandler()
        }

        override suspend fun updateUserOptions(changes: Map<String, String?>) {
            submittedBatches += LinkedHashMap(changes)
            updateHandler(changes)
        }
    }

    private fun testUser(id: Int, name: String) = AuthUserSession(
        userId = id,
        username = name,
        editCount = 128,
        groups = listOf("*", "user", "autoconfirmed"),
        registrationIso = "2020-05-01T00:00:00Z"
    )

    @Test
    fun loginFetchesRemoteOptionsAndCachesByUserId() = runTest {
        val sessionFlow = MutableStateFlow<AuthSessionState>(AuthSessionState.LoggedOut)
        val snapshotStore = InMemoryRemoteOptionsSnapshotStore()
        val gateway = FakePreferencesGateway(
            fetchHandler = {
                mapOf(
                    "minordefault" to "1",
                    "forceeditsummary" to "1",
                    "useeditwarning" to "0",
                    "editfont" to "sans-serif",
                    "rcdays" to "30",
                    "rclimit" to "100",
                    "hideminor" to "1",
                    "watchlistdays" to "14",
                    "wllimit" to "200",
                    "watchlisthideminor" to "1",
                    "showhiddencats" to "1"
                )
            }
        )

        val coordScope = CoroutineScope(StandardTestDispatcher(testScheduler) + SupervisorJob())
        try {
            val coordinator = UserSettingsCoordinator(
                gateway = gateway,
                authSessionState = sessionFlow,
                snapshotStore = snapshotStore,
                scope = coordScope,
                debounceMs = 500L,
                clockMs = { 1_700_000_000_000L }
            )
            runCurrent()

            assertEquals(AccountSettingsSyncState.LoggedOut, coordinator.accountSyncState.value)
            assertFalse(coordinator.setMinorDefault(true))

            sessionFlow.value = AuthSessionState.LoggedIn(testUser(42, "Reimu"))
            runCurrent()
            advanceUntilIdle()

            assertEquals(1, gateway.fetchCount)
            assertEquals(
                AccountSettingsSyncState.Synced(userId = 42, syncedAtMs = 1_700_000_000_000L),
                coordinator.accountSyncState.value
            )

            val editor = coordinator.editorDefaults.value
            assertTrue(editor.minorDefault)
            assertTrue(editor.forceEditSummary)
            assertFalse(editor.useEditWarning)
            assertEquals(WikiEditFont.SANS_SERIF, editor.editFont)

            val feed = coordinator.feedDefaults.value
            assertEquals(30, feed.recentChangesDays)
            assertEquals(100, feed.recentChangesLimit)
            assertTrue(feed.recentChangesHideMinor)
            assertEquals(14, feed.watchlistDays)
            assertEquals(200, feed.watchlistLimit)
            assertTrue(feed.watchlistHideMinor)

            assertTrue(coordinator.readingDisplayDefaults.value.showHiddenCategories)

            // Verify per-user snapshot persisted under userId = 42
            val cached = snapshotStore.read(42)
            assertNotNull(cached)
            assertEquals("30", cached!!["rcdays"])
            assertNull(snapshotStore.read(99))
        } finally {
            coordScope.cancel()
        }
    }

    @Test
    fun rapidUpdatesDebounceAndMergeIntoSingleBatchAndSkipNetNoOps() = runTest {
        val sessionFlow = MutableStateFlow<AuthSessionState>(
            AuthSessionState.LoggedIn(testUser(7, "Marisa"))
        )
        val snapshotStore = InMemoryRemoteOptionsSnapshotStore()
        val gateway = FakePreferencesGateway(
            fetchHandler = {
                mapOf(
                    "minordefault" to "0",
                    "rcdays" to "7",
                    "editfont" to "monospace"
                )
            }
        )

        val coordScope = CoroutineScope(StandardTestDispatcher(testScheduler) + SupervisorJob())
        try {
            val coordinator = UserSettingsCoordinator(
                gateway = gateway,
                authSessionState = sessionFlow,
                snapshotStore = snapshotStore,
                scope = coordScope,
                debounceMs = 500L
            )
            runCurrent()
            advanceUntilIdle()

            // Fire multiple edits within 500ms window
            assertTrue(coordinator.setMinorDefault(true))
            assertTrue(coordinator.setForceEditSummary(true))
            assertTrue(coordinator.setEditFont(WikiEditFont.SERIF))
            assertTrue(coordinator.setRecentChangesDays(30))
            assertTrue(coordinator.setShowHiddenCategories(true))
            // Toggle forceEditSummary back off before debounce expires -> cancels its diff
            assertTrue(coordinator.setForceEditSummary(false))

            // Optimistic UI projections reflect updates immediately (0ms)
            assertTrue(coordinator.editorDefaults.value.minorDefault)
            assertFalse(coordinator.editorDefaults.value.forceEditSummary)
            assertEquals(WikiEditFont.SERIF, coordinator.editorDefaults.value.editFont)
            assertEquals(30, coordinator.feedDefaults.value.recentChangesDays)
            assertTrue(coordinator.readingDisplayDefaults.value.showHiddenCategories)

            // Before 500ms: zero network calls yet
            advanceTimeBy(450L)
            runCurrent()
            assertEquals(0, gateway.submittedBatches.size)

            // Pass 500ms: exactly one coalesced batch submitted
            advanceTimeBy(100L)
            runCurrent()
            advanceUntilIdle()
            assertEquals(1, gateway.submittedBatches.size)
            assertEquals(
                mapOf(
                    "minordefault" to "1",
                    "editfont" to "serif",
                    "rcdays" to "30",
                    "showhiddencats" to "1"
                ),
                gateway.submittedBatches.single()
            )
            assertTrue(coordinator.accountSyncState.value is AccountSettingsSyncState.Synced)
            assertEquals("serif", snapshotStore.read(7)?.get("editfont"))
        } finally {
            coordScope.cancel()
        }
    }

    @Test
    fun failedWriteRollsBackToConfirmedStateEmitsErrorAndSupportsRetry() = runTest {
        val sessionFlow = MutableStateFlow<AuthSessionState>(
            AuthSessionState.LoggedIn(testUser(11, "Sakuya"))
        )
        val snapshotStore = InMemoryRemoteOptionsSnapshotStore()
        var shouldFailWrite = true
        val gateway = FakePreferencesGateway(
            fetchHandler = {
                mapOf(
                    "minordefault" to "0",
                    "rclimit" to "50"
                )
            },
            updateHandler = {
                if (shouldFailWrite) {
                    throw IOException("timeout")
                }
            }
        )

        val coordScope = CoroutineScope(StandardTestDispatcher(testScheduler) + SupervisorJob())
        try {
            val coordinator = UserSettingsCoordinator(
                gateway = gateway,
                authSessionState = sessionFlow,
                snapshotStore = snapshotStore,
                scope = coordScope,
                debounceMs = 500L
            )
            runCurrent()
            advanceUntilIdle()

            val collectedErrors = mutableListOf<SettingsSyncErrorEvent>()
            val errCollector = coordScope.launch {
                coordinator.syncErrors.collect { collectedErrors += it }
            }
            runCurrent()

            // Apply optimistic edits
            coordinator.setMinorDefault(true)
            coordinator.setRecentChangesLimit(200)
            assertTrue(coordinator.editorDefaults.value.minorDefault)
            assertEquals(200, coordinator.feedDefaults.value.recentChangesLimit)

            // Advance past debounce -> write fails -> auto rollback to server-confirmed state
            advanceTimeBy(550L)
            runCurrent()
            advanceUntilIdle()

            assertFalse(coordinator.editorDefaults.value.minorDefault)
            assertEquals(50, coordinator.feedDefaults.value.recentChangesLimit)
            val errState = coordinator.accountSyncState.value as? AccountSettingsSyncState.Error
            assertNotNull(errState)
            assertTrue(errState!!.isWriteFailure)
            assertEquals(1, collectedErrors.size)
            assertTrue(collectedErrors.single().canRetry)
            assertEquals(setOf("minordefault", "rclimit"), collectedErrors.single().failedKeys)

            // Now network recovers -> retry re-applies and commits the failed batch
            shouldFailWrite = false
            coordinator.retryLastFailedUpdate()
            assertTrue(coordinator.editorDefaults.value.minorDefault)
            assertEquals(200, coordinator.feedDefaults.value.recentChangesLimit)
            runCurrent()
            advanceUntilIdle()

            assertTrue(coordinator.accountSyncState.value is AccountSettingsSyncState.Synced)
            assertTrue(coordinator.editorDefaults.value.minorDefault)
            assertEquals(200, coordinator.feedDefaults.value.recentChangesLimit)
            assertEquals(2, gateway.submittedBatches.size)
            assertEquals("200", snapshotStore.read(11)?.get("rclimit"))

            errCollector.cancel()
        } finally {
            coordScope.cancel()
        }
    }

    @Test
    fun logoutAndAccountSwitchClearPreviousRemoteSnapshotAndCancelPendingWrites() = runTest {
        val sessionFlow = MutableStateFlow<AuthSessionState>(
            AuthSessionState.LoggedIn(testUser(101, "UserA"))
        )
        val snapshotStore = InMemoryRemoteOptionsSnapshotStore()
        var currentRemoteOptions = mapOf(
            "minordefault" to "1",
            "rcdays" to "90",
            "showhiddencats" to "1"
        )
        val gateway = FakePreferencesGateway(
            fetchHandler = { currentRemoteOptions }
        )

        val coordScope = CoroutineScope(StandardTestDispatcher(testScheduler) + SupervisorJob())
        try {
            val coordinator = UserSettingsCoordinator(
                gateway = gateway,
                authSessionState = sessionFlow,
                snapshotStore = snapshotStore,
                scope = coordScope,
                debounceMs = 500L
            )
            runCurrent()
            advanceUntilIdle()

            assertTrue(coordinator.editorDefaults.value.minorDefault)
            assertEquals(90, coordinator.feedDefaults.value.recentChangesDays)
            assertTrue(coordinator.readingDisplayDefaults.value.showHiddenCategories)
            assertNotNull(snapshotStore.read(101))

            // Queue a pending edit then log out BEFORE 500ms debounce fires
            coordinator.setRecentChangesLimit(200)
            sessionFlow.value = AuthSessionState.LoggedOut
            runCurrent()
            advanceTimeBy(600L)
            runCurrent()
            advanceUntilIdle()

            // Pending write must have been cancelled, cache wiped, projections reset to defaults
            assertEquals(0, gateway.submittedBatches.size)
            assertEquals(AccountSettingsSyncState.LoggedOut, coordinator.accountSyncState.value)
            assertNull(snapshotStore.read(101))
            assertTrue(snapshotStore.snapshotUserIds().isEmpty())
            assertFalse(coordinator.editorDefaults.value.minorDefault)
            assertEquals(7, coordinator.feedDefaults.value.recentChangesDays)
            assertEquals(50, coordinator.feedDefaults.value.recentChangesLimit)
            assertFalse(coordinator.readingDisplayDefaults.value.showHiddenCategories)

            // Log in as UserA again, then directly switch to UserB (without intermediate LoggedOut)
            sessionFlow.value = AuthSessionState.LoggedIn(testUser(101, "UserA"))
            runCurrent()
            advanceUntilIdle()
            assertNotNull(snapshotStore.read(101))
            assertTrue(coordinator.readingDisplayDefaults.value.showHiddenCategories)

            currentRemoteOptions = mapOf(
                "minordefault" to "0",
                "rcdays" to "14",
                "showhiddencats" to "0"
            )
            sessionFlow.value = AuthSessionState.LoggedIn(testUser(202, "UserB"))
            runCurrent()
            advanceUntilIdle()

            // UserA snapshot must be purged and UserB isolated cleanly
            assertNull(snapshotStore.read(101))
            assertNotNull(snapshotStore.read(202))
            assertEquals(setOf(202), snapshotStore.snapshotUserIds())
            assertFalse(coordinator.editorDefaults.value.minorDefault)
            assertEquals(14, coordinator.feedDefaults.value.recentChangesDays)
            assertFalse(coordinator.readingDisplayDefaults.value.showHiddenCategories)
        } finally {
            coordScope.cancel()
        }
    }

    @Test
    fun accountPreferencesApiRetriesSilentlyOnBadTokenOverHttp() = runTest {
        LoopbackApiServer().use { server ->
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
            val prefsApi = WikiAccountPreferencesApi(apiClient = apiClient, authRepository = authRepo)

            // 1. fetchUserOptions GET
            server.enqueue(
                """{"batchcomplete":true,"query":{"userinfo":{"id":5,"name":"Sanae","options":{"minordefault":1,"editfont":"serif"}}}}"""
            )
            val fetched = prefsApi.fetchUserOptions()
            assertEquals("1", fetched["minordefault"])
            assertEquals("serif", fetched["editfont"])

            // 2. updateUserOptions: csrf v1 -> badtoken -> csrf v2 -> success
            server.enqueue("""{"query":{"tokens":{"csrftoken":"csrf_old+\\"}}}""")
            server.enqueue("""{"error":{"code":"badtoken","info":"Invalid CSRF token."}}""")
            server.enqueue("""{"query":{"tokens":{"csrftoken":"csrf_new+\\"}}}""")
            server.enqueue("""{"options":"success"}""")

            prefsApi.updateUserOptions(linkedMapOf("minordefault" to "0", "rcdays" to "30"))

            assertEquals(5, server.requests.size)
            assertEquals("userinfo", server.requests[0].queryParams["meta"])
            assertEquals("options", server.requests[0].queryParams["uiprop"])

            val firstPost = server.requests[2]
            assertEquals("POST", firstPost.method)
            assertEquals("options", firstPost.formParams["action"])
            assertEquals("minordefault=0|rcdays=30", firstPost.formParams["change"])
            assertEquals("csrf_old+\\", firstPost.formParams["token"])

            val retryPost = server.requests[4]
            assertEquals("POST", retryPost.method)
            assertEquals("options", retryPost.formParams["action"])
            assertEquals("minordefault=0|rcdays=30", retryPost.formParams["change"])
            assertEquals("csrf_new+\\", retryPost.formParams["token"])
        }
    }

    // --- Minimal loopback HTTP test helpers ---

    private data class RecordedRequest(
        val method: String,
        val queryParams: Map<String, String>,
        val formParams: Map<String, String>
    )

    private class LoopbackApiServer : Closeable {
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
