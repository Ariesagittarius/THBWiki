package cc.thbwiki.reader.data.auth

import kotlinx.coroutines.test.runTest
import okhttp3.Cookie
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

class PersistentCookieJarTest {

    private class InMemoryCookieStorage(var raw: String? = null) : CookieStorage {
        override fun readBlocking(): String? = raw
        override fun writeBlocking(payload: String) {
            raw = payload
        }
        override suspend fun clear() {
            raw = null
        }
    }

    /**
     * Real JDK AES-256-GCM implementation mirroring [AndroidKeyStoreCookieCrypto]'s wire framing.
     */
    private class JvmAesGcmCookieCrypto(
        private val key: SecretKey = generateAes256Key()
    ) : CookieCrypto {
        private val random = SecureRandom()

        override fun encrypt(plainText: ByteArray): ByteArray {
            val iv = ByteArray(12).also { random.nextBytes(it) }
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(128, iv))
            val encrypted = cipher.doFinal(plainText)
            val out = ByteArray(2 + iv.size + encrypted.size)
            out[0] = 1
            out[1] = iv.size.toByte()
            System.arraycopy(iv, 0, out, 2, iv.size)
            System.arraycopy(encrypted, 0, out, 2 + iv.size, encrypted.size)
            return out
        }

        override fun decrypt(cipherText: ByteArray): ByteArray {
            require(cipherText.size > 16 && cipherText[0] == 1.toByte())
            val ivLen = cipherText[1].toInt() and 0xFF
            val iv = cipherText.copyOfRange(2, 2 + ivLen)
            val encrypted = cipherText.copyOfRange(2 + ivLen, cipherText.size)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, iv))
            return cipher.doFinal(encrypted)
        }

        companion object {
            fun generateAes256Key(): SecretKey =
                KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()
        }
    }

    @Test
    fun strictDomainIsolationAllowsOnlyThwikiAndTestDomain() {
        val storage = InMemoryCookieStorage()
        val crypto = JvmAesGcmCookieCrypto()
        var now = 1_700_000_000_000L
        val jar = PersistentCookieJar(storage = storage, crypto = crypto, clockMillis = { now })

        assertTrue(jar.isAllowedHost("thwiki.cc"))
        assertTrue(jar.isAllowedHost("THWIKI.CC"))
        assertTrue(jar.isAllowedHost("test.thwiki.cc"))

        // Sister sites, CDNs, and lookalike hosts must be rejected
        assertFalse(jar.isAllowedHost("cd.thwiki.cc"))
        assertFalse(jar.isAllowedHost("dream.thwiki.cc"))
        assertFalse(jar.isAllowedHost("upload.thbwiki.cc"))
        assertFalse(jar.isAllowedHost("avatar.thbwiki.cc"))
        assertFalse(jar.isAllowedHost("static.thbwiki.cc"))
        assertFalse(jar.isAllowedHost("evilthwiki.cc"))
        assertFalse(jar.isAllowedHost("thwiki.cc.evil.com"))
        assertFalse(jar.isAllowedHost("example.com"))

        val prodUrl = "https://thwiki.cc/api.php".toHttpUrl()
        val cdUrl = "https://cd.thwiki.cc/api.php".toHttpUrl()
        val cdnUrl = "https://upload.thbwiki.cc/a/ab/img.png".toHttpUrl()
        val evilUrl = "https://example.com/steal".toHttpUrl()

        // Cookies from disallowed hosts are completely ignored
        jar.saveFromResponse(
            cdUrl,
            listOf(Cookie.parse(cdUrl, "cd_sess=abc; Path=/")!!)
        )
        jar.saveFromResponse(
            evilUrl,
            listOf(Cookie.parse(evilUrl, "evil=1; Path=/")!!)
        )
        assertNull(storage.raw)

        // Valid session cookie on thwiki.cc (including wildcard Domain=.thwiki.cc)
        val prodCookie = Cookie.parse(
            prodUrl,
            "thwikicc_wiki_session=secret_sess_99; Domain=.thwiki.cc; Path=/; Secure; HttpOnly"
        )!!
        jar.saveFromResponse(prodUrl, listOf(prodCookie))

        // Sent to thwiki.cc
        val sentToProd = jar.loadForRequest(prodUrl)
        assertEquals(1, sentToProd.size)
        assertEquals("secret_sess_99", sentToProd.single().value)

        // Never leaked to sister subdomain, CDN, or external host
        assertTrue(jar.loadForRequest(cdUrl).isEmpty())
        assertTrue(jar.loadForRequest(cdnUrl).isEmpty())
        assertTrue(jar.loadForRequest(evilUrl).isEmpty())
    }

    @Test
    fun isolatesProductionAndTestDomainsFromEachOther() {
        val storage = InMemoryCookieStorage()
        val crypto = JvmAesGcmCookieCrypto()
        val jar = PersistentCookieJar(storage = storage, crypto = crypto)

        val prodUrl = "https://thwiki.cc/api.php".toHttpUrl()
        val testUrl = "https://test.thwiki.cc/api.php".toHttpUrl()

        val prodCookie = Cookie.parse(
            prodUrl,
            "thwikicc_wiki_session=prod_val; Domain=.thwiki.cc; Path=/; Secure; HttpOnly"
        )!!
        val testCookie = Cookie.parse(
            testUrl,
            "thwikicc_wiki_session=test_val; Path=/; Secure; HttpOnly"
        )!!

        jar.saveFromResponse(prodUrl, listOf(prodCookie))
        jar.saveFromResponse(testUrl, listOf(testCookie))

        val loadedProd = jar.loadForRequest(prodUrl)
        val loadedTest = jar.loadForRequest(testUrl)
        assertEquals(listOf("prod_val"), loadedProd.map { it.value })
        assertEquals(listOf("test_val"), loadedTest.map { it.value })
        assertTrue(jar.hasCookiesFor("thwiki.cc"))
        assertTrue(jar.hasCookiesFor("test.thwiki.cc"))
    }

    @Test
    fun encryptsSerializesAndReloadsAcrossJarInstances() {
        val storage = InMemoryCookieStorage()
        val crypto = JvmAesGcmCookieCrypto()
        val now = 1_700_000_000_000L
        val jar1 = PersistentCookieJar(storage = storage, crypto = crypto, clockMillis = { now })

        val prodUrl = "https://thwiki.cc/api.php".toHttpUrl()
        val futureExpiry = now + 86_400_000L * 30L
        val sessionCookie = Cookie.Builder()
            .name("thwikicc_wiki_session")
            .value("opaque_session_xyz")
            .hostOnlyDomain("thwiki.cc")
            .path("/")
            .secure()
            .httpOnly()
            .build()
        val tokenCookie = Cookie.Builder()
            .name("thwikicc_wikiToken")
            .value("persistent_tok_777")
            .domain("thwiki.cc")
            .path("/")
            .expiresAt(futureExpiry)
            .secure()
            .httpOnly()
            .build()

        jar1.saveFromResponse(prodUrl, listOf(sessionCookie, tokenCookie))

        // Ciphertext must not contain plaintext cookie names or values
        val persistedCipher = storage.raw
        assertNotNull(persistedCipher)
        assertFalse(persistedCipher!!.contains("opaque_session_xyz"))
        assertFalse(persistedCipher.contains("persistent_tok_777"))
        assertFalse(persistedCipher.contains("thwikicc_wiki_session"))

        // Fresh jar instance decrypts & restores identical cookies
        val jar2 = PersistentCookieJar(storage = storage, crypto = crypto, clockMillis = { now + 1000L })
        val restored = jar2.loadForRequest(prodUrl).associateBy { it.name }
        assertEquals(2, restored.size)
        assertEquals("opaque_session_xyz", restored["thwikicc_wiki_session"]?.value)
        assertTrue(restored["thwikicc_wiki_session"]?.httpOnly == true)
        assertTrue(restored["thwikicc_wiki_session"]?.secure == true)
        assertTrue(restored["thwikicc_wiki_session"]?.hostOnly == true)
        assertEquals("persistent_tok_777", restored["thwikicc_wikiToken"]?.value)
        assertTrue(restored["thwikicc_wikiToken"]?.persistent == true)
        assertEquals(futureExpiry, restored["thwikicc_wikiToken"]?.expiresAt)

        // Secure cookies must never be sent over plaintext HTTP
        val plainHttpUrl = "http://thwiki.cc/api.php".toHttpUrl()
        assertTrue(jar2.loadForRequest(plainHttpUrl).isEmpty())
    }

    @Test
    fun evictsExpiredAndDeletedCookiesAndClearsAll() = runTest {
        val storage = InMemoryCookieStorage()
        val crypto = JvmAesGcmCookieCrypto()
        var now = 1_700_000_000_000L
        val jar = PersistentCookieJar(storage = storage, crypto = crypto, clockMillis = { now })

        val prodUrl = "https://thwiki.cc/api.php".toHttpUrl()
        val shortLived = Cookie.Builder()
            .name("thwikicc_wikiToken")
            .value("tok_short")
            .hostOnlyDomain("thwiki.cc")
            .path("/")
            .expiresAt(now + 10_000L)
            .build()
        val session = Cookie.Builder()
            .name("thwikicc_wiki_session")
            .value("sess_active")
            .hostOnlyDomain("thwiki.cc")
            .path("/")
            .build()

        jar.saveFromResponse(prodUrl, listOf(shortLived, session))
        assertEquals(2, jar.loadForRequest(prodUrl).size)

        // Advance past shortLived expiry
        now += 20_000L
        assertEquals(listOf("thwikicc_wiki_session"), jar.loadForRequest(prodUrl).map { it.name })

        // MediaWiki logout deletion cookie ("deleted") removes the session cookie
        val deleteCookie = Cookie.Builder()
            .name("thwikicc_wiki_session")
            .value("deleted")
            .hostOnlyDomain("thwiki.cc")
            .path("/")
            .expiresAt(0L)
            .build()
        jar.saveFromResponse(prodUrl, listOf(deleteCookie))
        assertTrue(jar.loadForRequest(prodUrl).isEmpty())
        assertNull(storage.raw)

        // Save again and test clearAll()
        jar.saveFromResponse(prodUrl, listOf(session))
        assertTrue(jar.hasCookiesFor("thwiki.cc"))
        jar.clearAll()
        assertFalse(jar.hasCookiesFor("thwiki.cc"))
        assertTrue(jar.loadForRequest(prodUrl).isEmpty())
        assertNull(storage.raw)
    }

    @Test
    fun recoversGracefullyFromCorruptedCiphertext() {
        val storage = InMemoryCookieStorage(raw = "bm90LWEtdmFsaWQtYWVzLWdjbS1wYXlsb2Fk")
        val crypto = JvmAesGcmCookieCrypto()
        val jar = PersistentCookieJar(storage = storage, crypto = crypto)

        val prodUrl = "https://thwiki.cc/api.php".toHttpUrl()
        assertTrue(jar.loadForRequest(prodUrl).isEmpty())
        // Corrupt payload is cleaned up automatically
        assertNull(storage.raw)
    }
}
