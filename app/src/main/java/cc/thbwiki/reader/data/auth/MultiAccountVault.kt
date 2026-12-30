package cc.thbwiki.reader.data.auth

import android.content.Context
import androidx.compose.runtime.Immutable
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import cc.thbwiki.reader.data.model.WikiUserAccountKind
import cc.thbwiki.reader.data.model.WikiUserGroupBadge
import cc.thbwiki.reader.data.model.WikiUserGroupCatalog
import cc.thbwiki.reader.data.network.ThbWikiSiteConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.util.Base64
import java.util.Locale

/**
 * UI-safe summary of a saved THBWiki account slot.
 * Contains only public MediaWiki userinfo metadata — never cookies or credentials.
 */
@Immutable
data class SavedAccountSummary(
    val accountKey: String,
    val host: String,
    val userId: Int,
    val username: String,
    val editCount: Int = 0,
    val groups: List<String> = emptyList(),
    val lastUsedAtMs: Long = 0L
) {
    val avatarUrl: String
        get() = ThbWikiSiteConfig.avatarUrl(userId)

    val badges: List<WikiUserGroupBadge>
        get() = WikiUserGroupCatalog.resolveBadges(groups, WikiUserAccountKind.REGISTERED)

    val primaryGroupLabel: String
        get() = badges.firstOrNull()?.label ?: "注册用户"
}

@Serializable
internal data class StoredAccountSlot(
    val accountKey: String,
    val host: String,
    val userId: Int,
    val username: String,
    val editCount: Int = 0,
    val groups: List<String> = emptyList(),
    val registrationIso: String? = null,
    val isBlocked: Boolean = false,
    val rights: List<String> = emptyList(),
    val lastUsedAtMs: Long = 0L,
    val cookies: List<StoredCookieRecord> = emptyList()
) {
    fun toSummary(): SavedAccountSummary = SavedAccountSummary(
        accountKey = accountKey,
        host = host,
        userId = userId,
        username = username,
        editCount = editCount,
        groups = groups,
        lastUsedAtMs = lastUsedAtMs
    )
}

@Serializable
internal data class StoredAccountVaultPayload(
    val version: Int = 1,
    val activeAccountKey: String? = null,
    val slots: List<StoredAccountSlot> = emptyList()
)

class DataStoreMultiAccountVaultStorage(context: Context) : CookieStorage {
    private val appContext = context.applicationContext
    private val payloadKey = stringPreferencesKey("encrypted_multi_account_vault_v1")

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

private class InMemoryVaultStorage : CookieStorage {
    @Volatile
    private var payload: String? = null

    override fun readBlocking(): String? = payload

    override fun writeBlocking(payload: String) {
        this.payload = payload
    }

    override suspend fun clear() {
        payload = null
    }
}

private object PassThroughVaultCrypto : CookieCrypto {
    override fun encrypt(plainText: ByteArray): ByteArray = plainText
    override fun decrypt(cipherText: ByteArray): ByteArray = cipherText
}

/**
 * Encrypted multi-account session vault storing per-account MediaWiki session cookies
 * and lightweight profile metadata via AndroidKeyStore AES-256-GCM.
 *
 * Security invariants:
 * - Never persists plaintext passwords; stores only encrypted session cookies.
 * - Isolates accounts by `(host, userId)` key (`"thwiki.cc:12345"`).
 * - Gracefully wipes corrupted ciphertext without crash loops.
 */
class MultiAccountVault(
    private val storage: CookieStorage,
    private val crypto: CookieCrypto,
    private val clockMillis: () -> Long = System::currentTimeMillis
) {
    constructor(context: Context) : this(
        storage = DataStoreMultiAccountVaultStorage(context),
        crypto = AndroidKeyStoreCookieCrypto()
    )

    companion object {
        fun accountKey(host: String, userId: Int): String =
            "${host.trim().lowercase(Locale.ROOT)}:$userId"

        fun inMemory(clockMillis: () -> Long = System::currentTimeMillis): MultiAccountVault =
            MultiAccountVault(
                storage = InMemoryVaultStorage(),
                crypto = PassThroughVaultCrypto,
                clockMillis = clockMillis
            )
    }

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    private val lock = Any()
    private val slotsByKey = LinkedHashMap<String, StoredAccountSlot>()
    private var activeKey: String? = null
    private var loaded = false

    fun listAccounts(host: String? = null): List<SavedAccountSummary> {
        val normalizedHost = host?.trim()?.lowercase(Locale.ROOT)?.takeIf { it.isNotEmpty() }
        synchronized(lock) {
            ensureLoadedLocked()
            val currentActive = activeKey
            return slotsByKey.values
                .filter { slot -> normalizedHost == null || slot.host == normalizedHost }
                .sortedWith(
                    compareByDescending<StoredAccountSlot> { it.accountKey == currentActive }
                        .thenByDescending { it.lastUsedAtMs }
                        .thenBy { it.username.lowercase(Locale.ROOT) }
                )
                .map { it.toSummary() }
        }
    }

    fun getActiveAccountKey(): String? = synchronized(lock) {
        ensureLoadedLocked()
        activeKey
    }

    internal fun getSlot(accountKey: String): StoredAccountSlot? = synchronized(lock) {
        ensureLoadedLocked()
        slotsByKey[accountKey]
    }

    internal fun upsertSlot(
        host: String,
        user: AuthUserSession,
        cookies: List<StoredCookieRecord>,
        makeActive: Boolean = true
    ): StoredAccountSlot {
        val normalizedHost = host.trim().lowercase(Locale.ROOT)
        val key = accountKey(normalizedHost, user.userId)
        val now = clockMillis()
        val slot = StoredAccountSlot(
            accountKey = key,
            host = normalizedHost,
            userId = user.userId,
            username = user.username,
            editCount = user.editCount,
            groups = user.groups,
            registrationIso = user.registrationIso,
            isBlocked = user.isBlocked,
            rights = user.rights,
            lastUsedAtMs = now,
            cookies = cookies
        )
        synchronized(lock) {
            ensureLoadedLocked()
            slotsByKey[key] = slot
            if (makeActive) {
                activeKey = key
            }
            persistLocked()
        }
        return slot
    }

    fun setActiveAccountKey(accountKey: String?) {
        synchronized(lock) {
            ensureLoadedLocked()
            activeKey = accountKey?.takeIf { slotsByKey.containsKey(it) }
            persistLocked()
        }
    }

    internal fun removeSlot(accountKey: String): StoredAccountSlot? = synchronized(lock) {
        ensureLoadedLocked()
        val removed = slotsByKey.remove(accountKey)
        if (activeKey == accountKey) {
            activeKey = null
        }
        if (removed != null) {
            persistLocked()
        }
        removed
    }

    suspend fun clearAll() {
        synchronized(lock) {
            slotsByKey.clear()
            activeKey = null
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
            json.decodeFromString<StoredAccountVaultPayload>(jsonStr)
        }.getOrNull()

        if (restored == null) {
            slotsByKey.clear()
            activeKey = null
            runCatching { runBlocking(Dispatchers.IO) { storage.clear() } }
            return
        }

        val now = clockMillis()
        var droppedAny = false
        for (slot in restored.slots) {
            val normalizedHost = slot.host.trim().lowercase(Locale.ROOT)
            if (normalizedHost.isEmpty() || slot.userId <= 0 || slot.username.isBlank()) {
                droppedAny = true
                continue
            }
            val validCookies = slot.cookies.filter { record ->
                record.domain.equals(normalizedHost, ignoreCase = true) &&
                    record.name.isNotBlank() &&
                    record.value.isNotBlank() &&
                    (!record.persistent || record.expiresAt > now)
            }
            if (validCookies.isEmpty()) {
                droppedAny = true
                continue
            }
            val key = accountKey(normalizedHost, slot.userId)
            slotsByKey[key] = slot.copy(
                accountKey = key,
                host = normalizedHost,
                cookies = validCookies
            )
        }
        activeKey = restored.activeAccountKey?.takeIf { slotsByKey.containsKey(it) }
        if (droppedAny) {
            persistLocked()
        }
    }

    private fun persistLocked() {
        if (slotsByKey.isEmpty()) {
            runCatching { runBlocking(Dispatchers.IO) { storage.clear() } }
            return
        }
        runCatching {
            val payload = StoredAccountVaultPayload(
                version = 1,
                activeAccountKey = activeKey,
                slots = slotsByKey.values.toList()
            )
            val plainBytes = json.encodeToString(payload).toByteArray(Charsets.UTF_8)
            val cipherBytes = crypto.encrypt(plainBytes)
            val encoded = Base64.getEncoder().encodeToString(cipherBytes)
            storage.writeBlocking(encoded)
        }
    }
}
