package cc.thbwiki.reader.data.settings

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.first
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * Per-user persistence contract for caching the active account's last confirmed MediaWiki
 * `userinfo.options` snapshot. Implementations must strictly isolate snapshots by `userId`
 * and clear persisted data immediately on logout or account switch.
 */
interface RemoteOptionsSnapshotStore {
    suspend fun read(userId: Int): Map<String, String?>?
    suspend fun write(userId: Int, options: Map<String, String?>)
    suspend fun clear(userId: Int)
    suspend fun clearAll()
}

/**
 * Pure-JVM thread-safe in-memory snapshot store used in unit tests and default constructors.
 */
class InMemoryRemoteOptionsSnapshotStore : RemoteOptionsSnapshotStore {
    private val lock = Any()
    private val snapshots = HashMap<Int, Map<String, String?>>()

    override suspend fun read(userId: Int): Map<String, String?>? = synchronized(lock) {
        snapshots[userId]?.toMap()
    }

    override suspend fun write(userId: Int, options: Map<String, String?>) = synchronized(lock) {
        snapshots[userId] = LinkedHashMap(options)
    }

    override suspend fun clear(userId: Int) = synchronized(lock) {
        snapshots.remove(userId)
        Unit
    }

    override suspend fun clearAll() = synchronized(lock) {
        snapshots.clear()
    }

    fun snapshotUserIds(): Set<Int> = synchronized(lock) { snapshots.keys.toSet() }
}

private val Context.accountRemotePrefsDataStore by preferencesDataStore(name = "thbwiki_account_remote_prefs")

/**
 * DataStore-backed per-user remote options snapshot cache.
 * Stores at most one active `userId` snapshot at a time and refuses to return data if the stored
 * `userId` does not match the requested `userId`.
 */
class DataStoreRemoteOptionsSnapshotStore(
    private val context: Context
) : RemoteOptionsSnapshotStore {

    @Serializable
    private data class StoredSnapshotPayload(
        val userId: Int,
        val options: Map<String, String?> = emptyMap()
    )

    private val activeUserIdKey = intPreferencesKey("remote_prefs_user_id")
    private val payloadJsonKey = stringPreferencesKey("remote_prefs_payload_json")

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    override suspend fun read(userId: Int): Map<String, String?>? {
        if (userId <= 0) return null
        val prefs = runCatching { context.accountRemotePrefsDataStore.data.first() }.getOrNull()
            ?: return null
        val storedUserId = prefs[activeUserIdKey] ?: return null
        if (storedUserId != userId) return null
        val raw = prefs[payloadJsonKey].orEmpty()
        if (raw.isBlank()) return null
        return runCatching {
            val decoded = json.decodeFromString<StoredSnapshotPayload>(raw)
            if (decoded.userId == userId) decoded.options else null
        }.getOrNull()
    }

    override suspend fun write(userId: Int, options: Map<String, String?>) {
        if (userId <= 0) return
        val encoded = runCatching {
            json.encodeToString(StoredSnapshotPayload(userId = userId, options = options))
        }.getOrNull() ?: return
        runCatching {
            context.accountRemotePrefsDataStore.edit { prefs ->
                prefs[activeUserIdKey] = userId
                prefs[payloadJsonKey] = encoded
            }
        }
    }

    override suspend fun clear(userId: Int) {
        runCatching {
            context.accountRemotePrefsDataStore.edit { prefs ->
                if (prefs[activeUserIdKey] == userId) {
                    prefs.remove(activeUserIdKey)
                    prefs.remove(payloadJsonKey)
                }
            }
        }
    }

    override suspend fun clearAll() {
        runCatching {
            context.accountRemotePrefsDataStore.edit { prefs ->
                prefs.remove(activeUserIdKey)
                prefs.remove(payloadJsonKey)
            }
        }
    }
}
