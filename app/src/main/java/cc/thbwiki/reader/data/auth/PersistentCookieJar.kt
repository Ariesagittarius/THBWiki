package cc.thbwiki.reader.data.auth

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import okhttp3.Cookie
import okhttp3.CookieJar
import okhttp3.HttpUrl
import java.security.KeyStore
import java.util.Base64
import java.util.Locale
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Encryption abstraction for session cookie persistence so production uses AndroidKeyStore
 * AES-256-GCM while pure JVM unit tests can exercise real AES-GCM without Android framework stubs.
 */
interface CookieCrypto {
    fun encrypt(plainText: ByteArray): ByteArray
    fun decrypt(cipherText: ByteArray): ByteArray
}

/**
 * Persistence abstraction backed by a dedicated Preferences DataStore in production
 * and an in-memory store in pure JVM unit tests.
 */
interface CookieStorage {
    fun readBlocking(): String?
    fun writeBlocking(payload: String)
    suspend fun clear()
}

/**
 * Hardware-backed (where available) AndroidKeyStore AES-256-GCM encryptor.
 * Avoids the deprecated `androidx.security:security-crypto` artifact completely.
 *
 * Wire format: `[version:1B][ivLen:1B][iv:12B][ciphertext + 16B GCM auth tag]`.
 */
class AndroidKeyStoreCookieCrypto(
    private val keyAlias: String = DEFAULT_KEY_ALIAS
) : CookieCrypto {

    companion object {
        private const val ANDROID_KEYSTORE = "AndroidKeyStore"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
        private const val GCM_TAG_BITS = 128
        private const val FORMAT_VERSION: Byte = 1
        const val DEFAULT_KEY_ALIAS = "thbwiki_auth_cookie_aes256_gcm_v1"
    }

    private fun getOrCreateSecretKey(): SecretKey {
        val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        val existing = (keyStore.getEntry(keyAlias, null) as? KeyStore.SecretKeyEntry)?.secretKey
        if (existing != null) return existing

        val keyGenerator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        val spec = KeyGenParameterSpec.Builder(
            keyAlias,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .setRandomizedEncryptionRequired(true)
            .build()
        keyGenerator.init(spec)
        return keyGenerator.generateKey()
    }

    override fun encrypt(plainText: ByteArray): ByteArray {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateSecretKey())
        val iv = cipher.iv
        require(iv != null && iv.size in 12..32) { "Unexpected GCM IV length" }
        val encrypted = cipher.doFinal(plainText)
        val output = ByteArray(2 + iv.size + encrypted.size)
        output[0] = FORMAT_VERSION
        output[1] = iv.size.toByte()
        System.arraycopy(iv, 0, output, 2, iv.size)
        System.arraycopy(encrypted, 0, output, 2 + iv.size, encrypted.size)
        return output
    }

    override fun decrypt(cipherText: ByteArray): ByteArray {
        require(cipherText.size > 16) { "Ciphertext payload too short" }
        require(cipherText[0] == FORMAT_VERSION) { "Unsupported cookie ciphertext version" }
        val ivLen = cipherText[1].toInt() and 0xFF
        require(ivLen in 12..32 && cipherText.size > 2 + ivLen) { "Malformed GCM IV framing" }
        val iv = cipherText.copyOfRange(2, 2 + ivLen)
        val encrypted = cipherText.copyOfRange(2 + ivLen, cipherText.size)

        val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        val key = (keyStore.getEntry(keyAlias, null) as? KeyStore.SecretKeyEntry)?.secretKey
            ?: throw IllegalStateException("AndroidKeyStore key missing for alias $keyAlias")
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(GCM_TAG_BITS, iv))
        return cipher.doFinal(encrypted)
    }
}

internal val Context.authCookieDataStore by preferencesDataStore(name = "thbwiki_auth_cookies")

class DataStoreCookieStorage(context: Context) : CookieStorage {
    private val appContext = context.applicationContext
    private val payloadKey = stringPreferencesKey("encrypted_session_cookies_v1")

    override fun readBlocking(): String? = runBlocking(Dispatchers.IO) {
        appContext.authCookieDataStore.data.first()[payloadKey]
    }

    override fun writeBlocking(payload: String) {
        runBlocking(Dispatchers.IO) {
            appContext.authCookieDataStore.edit { prefs ->
                prefs[payloadKey] = payload
            }
        }
    }

    override suspend fun clear() {
        appContext.authCookieDataStore.edit { prefs ->
            prefs.remove(payloadKey)
        }
    }
}

@Serializable
internal data class StoredCookieRecord(
    val name: String,
    val value: String,
    val expiresAt: Long,
    val domain: String,
    val path: String,
    val secure: Boolean,
    val httpOnly: Boolean,
    val hostOnly: Boolean,
    val persistent: Boolean
) {
    fun toOkHttpCookie(): Cookie? = runCatching {
        val builder = Cookie.Builder()
            .name(name)
            .value(value)
            .path(path)
        if (hostOnly) {
            builder.hostOnlyDomain(domain)
        } else {
            builder.domain(domain)
        }
        if (persistent) {
            builder.expiresAt(expiresAt)
        }
        if (secure) builder.secure()
        if (httpOnly) builder.httpOnly()
        builder.build()
    }.getOrNull()

    companion object {
        fun fromOkHttpCookie(cookie: Cookie): StoredCookieRecord = StoredCookieRecord(
            name = cookie.name,
            value = cookie.value,
            expiresAt = cookie.expiresAt,
            domain = cookie.domain.trim().trimStart('.').lowercase(Locale.ROOT),
            path = cookie.path,
            secure = cookie.secure,
            httpOnly = cookie.httpOnly,
            hostOnly = cookie.hostOnly,
            persistent = cookie.persistent
        )
    }
}

/**
 * Domain-scoped, AES-256-GCM encrypted OkHttp [CookieJar] for THBWiki MediaWiki sessions.
 *
 * Security invariants:
 * - Strictly accepts, persists, and sends cookies ONLY for `thwiki.cc` and `test.thwiki.cc`.
 * - Prevents cross-host cookie leakage between `thwiki.cc`, `test.thwiki.cc`, sister subdomains
 *   (`cd.thwiki.cc`, `dream.thwiki.cc`), and media CDNs (`*.thbwiki.cc`).
 * - Never stores plaintext credentials; persists only encrypted MediaWiki session cookies.
 * - Gracefully wipes corrupted ciphertext (e.g. after device backup restore) without crashing.
 */
class PersistentCookieJar(
    private val storage: CookieStorage,
    private val crypto: CookieCrypto,
    private val clockMillis: () -> Long = System::currentTimeMillis,
    allowedHosts: Set<String> = ALLOWED_AUTH_HOSTS
) : CookieJar {

    constructor(context: Context) : this(
        storage = DataStoreCookieStorage(context),
        crypto = AndroidKeyStoreCookieCrypto()
    )

    companion object {
        val ALLOWED_AUTH_HOSTS: Set<String> = setOf(
            "thwiki.cc",
            "test.thwiki.cc"
        )
    }

    private data class CookieKey(
        val domain: String,
        val path: String,
        val name: String
    )

    private val normalizedAllowedHosts: Set<String> = allowedHosts
        .map { it.trim().lowercase(Locale.ROOT) }
        .filter { it.isNotEmpty() }
        .toSet()

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    private val lock = Any()
    private val cookieStore = LinkedHashMap<CookieKey, StoredCookieRecord>()
    private var loaded = false

    fun isAllowedHost(host: String?): Boolean {
        val normalized = host?.trim()?.lowercase(Locale.ROOT)?.takeIf { it.isNotEmpty() } ?: return false
        return normalized in normalizedAllowedHosts
    }

    override fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>) {
        if (cookies.isEmpty()) return
        val requestHost = url.host.trim().lowercase(Locale.ROOT)
        if (!isAllowedHost(requestHost)) return

        val now = clockMillis()
        synchronized(lock) {
            ensureLoadedLocked()
            var changed = false

            for (cookie in cookies) {
                val cookieDomain = cookie.domain.trim().trimStart('.').lowercase(Locale.ROOT)
                if (!isAllowedHost(cookieDomain)) continue
                if (cookieDomain != requestHost) continue
                if (!cookie.matches(url)) continue

                val key = CookieKey(
                    domain = cookieDomain,
                    path = cookie.path,
                    name = cookie.name
                )
                val isExpired = cookie.persistent && cookie.expiresAt <= now
                val isDeletion = cookie.value.isEmpty() ||
                    cookie.value.equals("deleted", ignoreCase = true)

                if (isExpired || isDeletion) {
                    if (cookieStore.remove(key) != null) {
                        changed = true
                    }
                } else {
                    val record = StoredCookieRecord.fromOkHttpCookie(cookie)
                    if (cookieStore[key] != record) {
                        cookieStore[key] = record
                        changed = true
                    }
                }
            }

            if (changed) {
                persistLocked()
            }
        }
    }

    override fun loadForRequest(url: HttpUrl): List<Cookie> {
        val requestHost = url.host.trim().lowercase(Locale.ROOT)
        if (!isAllowedHost(requestHost)) return emptyList()

        val now = clockMillis()
        synchronized(lock) {
            ensureLoadedLocked()
            val validCookies = mutableListOf<Cookie>()
            val expiredKeys = mutableListOf<CookieKey>()

            for ((key, record) in cookieStore) {
                if (!isAllowedHost(record.domain)) {
                    expiredKeys.add(key)
                    continue
                }
                if (record.persistent && record.expiresAt <= now) {
                    expiredKeys.add(key)
                    continue
                }
                // Strictly isolate `thwiki.cc` and `test.thwiki.cc` cookies from each other.
                if (record.domain != requestHost) continue

                val okCookie = record.toOkHttpCookie()
                if (okCookie == null) {
                    expiredKeys.add(key)
                    continue
                }
                if (okCookie.matches(url)) {
                    validCookies.add(okCookie)
                }
            }

            if (expiredKeys.isNotEmpty()) {
                expiredKeys.forEach { cookieStore.remove(it) }
                persistLocked()
            }

            return validCookies
        }
    }

    /**
     * Returns whether at least one unexpired session cookie is currently stored for [host].
     * Used on cold start to skip redundant network userinfo probes for logged-out readers.
     */
    fun hasCookiesFor(host: String): Boolean {
        val normalizedHost = host.trim().lowercase(Locale.ROOT)
        if (!isAllowedHost(normalizedHost)) return false
        val now = clockMillis()
        synchronized(lock) {
            ensureLoadedLocked()
            return cookieStore.values.any { record ->
                record.domain == normalizedHost &&
                    (!record.persistent || record.expiresAt > now)
            }
        }
    }

    /**
     * Exports a defensive snapshot of all unexpired cookies currently held for [host].
     */
    internal fun exportCookiesForHost(host: String): List<StoredCookieRecord> {
        val normalizedHost = host.trim().lowercase(Locale.ROOT)
        if (!isAllowedHost(normalizedHost)) return emptyList()
        val now = clockMillis()
        synchronized(lock) {
            ensureLoadedLocked()
            return cookieStore.values.filter { record ->
                record.domain == normalizedHost &&
                    (!record.persistent || record.expiresAt > now)
            }
        }
    }

    /**
     * Atomically replaces all cookies for [host] with [records] and persists the updated jar.
     * Cookies belonging to other allowed hosts (e.g. `test.thwiki.cc`) are left untouched.
     */
    internal fun replaceCookiesForHost(host: String, records: List<StoredCookieRecord>) {
        val normalizedHost = host.trim().lowercase(Locale.ROOT)
        if (!isAllowedHost(normalizedHost)) return
        val now = clockMillis()
        synchronized(lock) {
            ensureLoadedLocked()
            val toRemove = cookieStore.keys.filter { it.domain == normalizedHost }
            toRemove.forEach { cookieStore.remove(it) }
            for (record in records) {
                val domain = record.domain.trim().trimStart('.').lowercase(Locale.ROOT)
                val expired = record.persistent && record.expiresAt <= now
                if (domain != normalizedHost || expired || record.name.isBlank() || record.value.isBlank()) {
                    continue
                }
                val clean = record.copy(domain = domain)
                cookieStore[CookieKey(domain, clean.path, clean.name)] = clean
            }
            persistLocked()
        }
    }

    /**
     * Clears only cookies belonging to [host] and persists the remaining jar.
     */
    internal fun clearCookiesForHost(host: String) {
        replaceCookiesForHost(host, emptyList())
    }

    /**
     * Completely wipes all in-memory and encrypted DataStore cookies.
     */
    suspend fun clearAll() {
        synchronized(lock) {
            cookieStore.clear()
            loaded = true
        }
        runCatching { storage.clear() }
    }

    private fun ensureLoadedLocked() {
        if (loaded) return
        loaded = true
        val rawEncoded = runCatching { storage.readBlocking() }.getOrNull()
        if (rawEncoded.isNullOrBlank()) return

        val restored = runCatching {
            val cipherBytes = Base64.getDecoder().decode(rawEncoded)
            val plainBytes = crypto.decrypt(cipherBytes)
            val jsonStr = plainBytes.toString(Charsets.UTF_8)
            json.decodeFromString<List<StoredCookieRecord>>(jsonStr)
        }.getOrNull()

        if (restored == null) {
            // Ciphertext or Keystore key was corrupted/invalidated; wipe safely to avoid crash loops.
            cookieStore.clear()
            runCatching { runBlocking(Dispatchers.IO) { storage.clear() } }
            return
        }

        val now = clockMillis()
        var droppedAny = false
        for (record in restored) {
            val domain = record.domain.trim().trimStart('.').lowercase(Locale.ROOT)
            val expired = record.persistent && record.expiresAt <= now
            if (!isAllowedHost(domain) || expired || record.name.isBlank() || record.value.isBlank()) {
                droppedAny = true
                continue
            }
            val cleanRecord = record.copy(domain = domain)
            cookieStore[CookieKey(domain, cleanRecord.path, cleanRecord.name)] = cleanRecord
        }
        if (droppedAny) {
            persistLocked()
        }
    }

    private fun persistLocked() {
        val records = cookieStore.values.toList()
        if (records.isEmpty()) {
            runCatching { runBlocking(Dispatchers.IO) { storage.clear() } }
            return
        }
        runCatching {
            val plainBytes = json.encodeToString(records).toByteArray(Charsets.UTF_8)
            val cipherBytes = crypto.encrypt(plainBytes)
            val encoded = Base64.getEncoder().encodeToString(cipherBytes)
            storage.writeBlocking(encoded)
        }
    }
}
