package cc.thbwiki.reader.data.repository

import cc.thbwiki.reader.data.local.OfflineArticleDao
import cc.thbwiki.reader.data.local.OfflineArticleEntity
import cc.thbwiki.reader.data.local.OfflineArticleMetadata
import cc.thbwiki.reader.data.local.OfflinePinMode
import cc.thbwiki.reader.data.local.toMetadata
import cc.thbwiki.reader.data.model.RemoteRevisionHead
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap

/**
 * Storage contract for lightweight Room metadata & reading-state index rows,
 * enabling pure-JVM unit tests without an Android Context.
 */
interface OfflineArticleStore {
    fun observeAllMetadata(): Flow<List<OfflineArticleMetadata>>
    fun observeMetadataByTitle(normalizedTitle: String): Flow<OfflineArticleMetadata?>
    fun observeExists(normalizedTitle: String): Flow<Boolean>
    fun observeTotalBytes(): Flow<Long>
    fun observeCount(): Flow<Int>
    suspend fun getByTitle(normalizedTitle: String): OfflineArticleEntity?
    suspend fun getAll(): List<OfflineArticleEntity>
    suspend fun getAllContentSha256s(): Set<String>
    suspend fun getAllHeroMediaHashes(): Set<String>
    suspend fun exists(normalizedTitle: String): Boolean
    suspend fun getTotalBytes(): Long
    suspend fun upsert(entity: OfflineArticleEntity)
    suspend fun touchLastAccessed(normalizedTitle: String, accessedAt: Long)
    suspend fun updateReadingState(normalizedTitle: String, readingStateJson: String, accessedAt: Long)
    suspend fun updatePinMode(normalizedTitle: String, pinMode: OfflinePinMode)
    suspend fun deleteByTitle(normalizedTitle: String)
    suspend fun deleteByTitles(normalizedTitles: List<String>)
    suspend fun clearAll()
}

class RoomOfflineArticleStore(
    private val dao: OfflineArticleDao
) : OfflineArticleStore {
    override fun observeAllMetadata(): Flow<List<OfflineArticleMetadata>> =
        dao.observeAll().map { list -> list.map { it.toMetadata() } }

    override fun observeMetadataByTitle(normalizedTitle: String): Flow<OfflineArticleMetadata?> =
        dao.observeByTitle(normalizedTitle).map { it?.toMetadata() }

    override fun observeExists(normalizedTitle: String): Flow<Boolean> =
        dao.observeExists(normalizedTitle)

    override fun observeTotalBytes(): Flow<Long> = dao.observeTotalBytes()
    override fun observeCount(): Flow<Int> = dao.observeCount()

    override suspend fun getByTitle(normalizedTitle: String): OfflineArticleEntity? =
        dao.getByTitle(normalizedTitle)

    override suspend fun getAll(): List<OfflineArticleEntity> = dao.getAll()

    override suspend fun getAllContentSha256s(): Set<String> =
        dao.getAllContentSha256s().filter { it.isNotBlank() }.toSet()

    override suspend fun getAllHeroMediaHashes(): Set<String> =
        dao.getAllHeroMediaHashes().filter { it.isNotBlank() }.toSet()

    override suspend fun exists(normalizedTitle: String): Boolean = dao.exists(normalizedTitle)
    override suspend fun getTotalBytes(): Long = dao.getTotalBytes()
    override suspend fun upsert(entity: OfflineArticleEntity) = dao.upsert(entity)

    override suspend fun touchLastAccessed(normalizedTitle: String, accessedAt: Long) =
        dao.touchLastAccessed(normalizedTitle, accessedAt)

    override suspend fun updateReadingState(
        normalizedTitle: String,
        readingStateJson: String,
        accessedAt: Long
    ) = dao.updateReadingState(normalizedTitle, readingStateJson, accessedAt)

    override suspend fun updatePinMode(normalizedTitle: String, pinMode: OfflinePinMode) =
        dao.updatePinMode(normalizedTitle, pinMode.name)

    override suspend fun deleteByTitle(normalizedTitle: String) =
        dao.deleteByTitle(normalizedTitle)

    override suspend fun deleteByTitles(normalizedTitles: List<String>) {
        if (normalizedTitles.isEmpty()) return
        normalizedTitles.chunked(200).forEach { chunk ->
            dao.deleteByTitles(chunk)
        }
    }

    override suspend fun clearAll() = dao.clearAll()
}

class InMemoryOfflineArticleStore : OfflineArticleStore {
    private val state = MutableStateFlow<Map<String, OfflineArticleEntity>>(emptyMap())

    override fun observeAllMetadata(): Flow<List<OfflineArticleMetadata>> =
        state.map { map -> map.values.sortedByDescending { it.savedAt }.map { it.toMetadata() } }

    override fun observeMetadataByTitle(normalizedTitle: String): Flow<OfflineArticleMetadata?> =
        state.map { map -> map[normalizedTitle]?.toMetadata() }

    override fun observeExists(normalizedTitle: String): Flow<Boolean> =
        state.map { map -> map.containsKey(normalizedTitle) }

    override fun observeTotalBytes(): Flow<Long> =
        state.map { map -> map.values.sumOf { it.compressedBytes } }

    override fun observeCount(): Flow<Int> = state.map { it.size }

    override suspend fun getByTitle(normalizedTitle: String): OfflineArticleEntity? =
        state.value[normalizedTitle]

    override suspend fun getAll(): List<OfflineArticleEntity> =
        state.value.values.sortedByDescending { it.savedAt }

    override suspend fun getAllContentSha256s(): Set<String> =
        state.value.values.mapNotNull { it.contentSha256.takeIf(String::isNotBlank) }.toSet()

    override suspend fun getAllHeroMediaHashes(): Set<String> =
        state.value.values.mapNotNull { it.heroMediaHash?.takeIf(String::isNotBlank) }.toSet()

    override suspend fun exists(normalizedTitle: String): Boolean =
        state.value.containsKey(normalizedTitle)

    override suspend fun getTotalBytes(): Long =
        state.value.values.sumOf { it.compressedBytes }

    override suspend fun upsert(entity: OfflineArticleEntity) {
        state.update { current -> current + (entity.normalizedTitle to entity) }
    }

    override suspend fun touchLastAccessed(normalizedTitle: String, accessedAt: Long) {
        state.update { current ->
            val existing = current[normalizedTitle] ?: return@update current
            current + (normalizedTitle to existing.copy(lastAccessedAt = accessedAt))
        }
    }

    override suspend fun updateReadingState(
        normalizedTitle: String,
        readingStateJson: String,
        accessedAt: Long
    ) {
        state.update { current ->
            val existing = current[normalizedTitle] ?: return@update current
            current + (normalizedTitle to existing.copy(
                readingStateJson = readingStateJson,
                lastAccessedAt = accessedAt
            ))
        }
    }

    override suspend fun updatePinMode(normalizedTitle: String, pinMode: OfflinePinMode) {
        state.update { current ->
            val existing = current[normalizedTitle] ?: return@update current
            current + (normalizedTitle to existing.copy(pinMode = pinMode.name))
        }
    }

    override suspend fun deleteByTitle(normalizedTitle: String) {
        state.update { current -> current - normalizedTitle }
    }

    override suspend fun deleteByTitles(normalizedTitles: List<String>) {
        if (normalizedTitles.isEmpty()) return
        val toRemove = normalizedTitles.toSet()
        state.update { current -> current - toRemove }
    }

    override suspend fun clearAll() {
        state.value = emptyMap()
    }
}

data class OrphanGcResult(
    val deletedSnapshotFiles: Int = 0,
    val deletedMediaFiles: Int = 0,
    val reclaimedBytes: Long = 0L
)

/**
 * Decoupled file-backed store for Gzip-compressed `action=parse` article snapshots,
 * content-addressed at `filesDir/offline_snapshots/<sha256>.gz`.
 */
interface OfflineSnapshotFileStore {
    suspend fun writeSnapshot(sha256: String, gzipBytes: ByteArray): Long
    suspend fun readSnapshot(sha256: String): ByteArray?
    suspend fun exists(sha256: String): Boolean
    suspend fun deleteSnapshot(sha256: String): Boolean
    suspend fun listSnapshotHashes(): Set<String>
    suspend fun totalBytes(): Long
    suspend fun pruneOrphans(referencedHashes: Set<String>): Pair<Int, Long>
    suspend fun clearAll()
}

class FileOfflineSnapshotStore(
    private val rootDir: File
) : OfflineSnapshotFileStore {

    private fun snapshotFile(sha256: String): File = File(rootDir, "$sha256.gz")

    override suspend fun writeSnapshot(sha256: String, gzipBytes: ByteArray): Long = withContext(Dispatchers.IO) {
        require(sha256.isNotBlank()) { "contentSha256 不能为空" }
        if (!rootDir.exists()) rootDir.mkdirs()
        val target = snapshotFile(sha256)
        if (target.isFile && target.length() == gzipBytes.size.toLong() && target.length() > 0L) {
            return@withContext target.length()
        }
        val tmp = File(rootDir, "$sha256.gz.tmp.${Thread.currentThread().id}")
        try {
            tmp.writeBytes(gzipBytes)
            if (target.exists()) target.delete()
            if (!tmp.renameTo(target)) {
                tmp.copyTo(target, overwrite = true)
                tmp.delete()
            }
            target.length()
        } finally {
            if (tmp.exists()) tmp.delete()
        }
    }

    override suspend fun readSnapshot(sha256: String): ByteArray? = withContext(Dispatchers.IO) {
        if (sha256.isBlank()) return@withContext null
        val file = snapshotFile(sha256)
        if (!file.isFile) null else runCatching { file.readBytes() }.getOrNull()
    }

    override suspend fun exists(sha256: String): Boolean = withContext(Dispatchers.IO) {
        sha256.isNotBlank() && snapshotFile(sha256).isFile
    }

    override suspend fun deleteSnapshot(sha256: String): Boolean = withContext(Dispatchers.IO) {
        if (sha256.isBlank()) return@withContext false
        snapshotFile(sha256).delete()
    }

    override suspend fun listSnapshotHashes(): Set<String> = withContext(Dispatchers.IO) {
        if (!rootDir.isDirectory) return@withContext emptySet()
        rootDir.listFiles()
            ?.filter { it.isFile && it.name.endsWith(".gz") }
            ?.map { it.name.removeSuffix(".gz") }
            ?.toSet()
            .orEmpty()
    }

    override suspend fun totalBytes(): Long = withContext(Dispatchers.IO) {
        if (!rootDir.isDirectory) return@withContext 0L
        rootDir.listFiles()?.filter { it.isFile }?.sumOf { it.length() } ?: 0L
    }

    override suspend fun pruneOrphans(referencedHashes: Set<String>): Pair<Int, Long> = withContext(Dispatchers.IO) {
        if (!rootDir.isDirectory) return@withContext 0 to 0L
        var deletedCount = 0
        var reclaimed = 0L
        rootDir.listFiles()?.forEach { file ->
            if (!file.isFile) return@forEach
            val name = file.name
            val isStaleTmp = name.contains(".tmp")
            val hash = if (name.endsWith(".gz")) name.removeSuffix(".gz") else null
            if (isStaleTmp || hash == null || hash !in referencedHashes) {
                val len = file.length()
                if (file.delete()) {
                    deletedCount++
                    reclaimed += len
                }
            }
        }
        deletedCount to reclaimed
    }

    override suspend fun clearAll() = withContext(Dispatchers.IO) {
        if (rootDir.isDirectory) {
            rootDir.listFiles()?.forEach { it.delete() }
        }
    }
}

class InMemoryOfflineSnapshotFileStore : OfflineSnapshotFileStore {
    private val blobs = ConcurrentHashMap<String, ByteArray>()

    override suspend fun writeSnapshot(sha256: String, gzipBytes: ByteArray): Long {
        blobs[sha256] = gzipBytes.copyOf()
        return gzipBytes.size.toLong()
    }

    override suspend fun readSnapshot(sha256: String): ByteArray? = blobs[sha256]?.copyOf()
    override suspend fun exists(sha256: String): Boolean = blobs.containsKey(sha256)
    override suspend fun deleteSnapshot(sha256: String): Boolean = blobs.remove(sha256) != null
    override suspend fun listSnapshotHashes(): Set<String> = blobs.keys.toSet()
    override suspend fun totalBytes(): Long = blobs.values.sumOf { it.size.toLong() }

    override suspend fun pruneOrphans(referencedHashes: Set<String>): Pair<Int, Long> {
        var count = 0
        var bytes = 0L
        val orphans = blobs.keys.filter { it !in referencedHashes }
        orphans.forEach { key ->
            blobs.remove(key)?.let { removed ->
                count++
                bytes += removed.size.toLong()
            }
        }
        return count to bytes
    }

    override suspend fun clearAll() {
        blobs.clear()
    }
}

/**
 * Controlled-quota, content-hash deduplicated store for pinned hero/infobox media of offline
 * articles (`filesDir/offline_media/<sha256>.bin`), layered above Coil's general cache.
 */
interface OfflineMediaPinStore {
    suspend fun pinBytes(bytes: ByteArray): String
    fun resolvePinnedFilePath(mediaHash: String?): String?
    suspend fun totalBytes(): Long
    suspend fun pruneOrphans(referencedHashes: Set<String>): Pair<Int, Long>
    suspend fun clearAll()
}

class FileOfflineMediaPinStore(
    private val rootDir: File,
    val maxTotalBytes: Long = DEFAULT_MAX_MEDIA_BYTES
) : OfflineMediaPinStore {

    companion object {
        const val DEFAULT_MAX_MEDIA_BYTES = 64L * 1024L * 1024L
        const val MAX_SINGLE_MEDIA_BYTES = 6L * 1024L * 1024L

        fun sha256Hex(bytes: ByteArray): String {
            val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
            return digest.joinToString("") { "%02x".format(it) }
        }
    }

    private fun mediaFile(hash: String): File = File(rootDir, "$hash.bin")

    override suspend fun pinBytes(bytes: ByteArray): String = withContext(Dispatchers.IO) {
        require(bytes.isNotEmpty()) { "图片数据为空" }
        require(bytes.size <= MAX_SINGLE_MEDIA_BYTES) { "图片体积超出单图离线配额" }
        if (!rootDir.exists()) rootDir.mkdirs()

        val hash = sha256Hex(bytes)
        val target = mediaFile(hash)
        if (target.isFile && target.length() == bytes.size.toLong()) {
            target.setLastModified(System.currentTimeMillis())
            return@withContext hash
        }

        enforceQuotaBeforeWrite(bytes.size.toLong())

        val tmp = File(rootDir, "$hash.bin.tmp.${Thread.currentThread().id}")
        try {
            tmp.writeBytes(bytes)
            if (target.exists()) target.delete()
            if (!tmp.renameTo(target)) {
                tmp.copyTo(target, overwrite = true)
                tmp.delete()
            }
        } finally {
            if (tmp.exists()) tmp.delete()
        }
        hash
    }

    private fun enforceQuotaBeforeWrite(incomingBytes: Long) {
        val existing = rootDir.listFiles()?.filter { it.isFile && it.name.endsWith(".bin") }.orEmpty()
        var currentTotal = existing.sumOf { it.length() }
        if (currentTotal + incomingBytes <= maxTotalBytes) return
        val sortedByOldest = existing.sortedBy { it.lastModified() }
        for (candidate in sortedByOldest) {
            if (currentTotal + incomingBytes <= maxTotalBytes) break
            val len = candidate.length()
            if (candidate.delete()) {
                currentTotal -= len
            }
        }
    }

    override fun resolvePinnedFilePath(mediaHash: String?): String? {
        val clean = mediaHash?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        val f = mediaFile(clean)
        return if (f.isFile && f.length() > 0L) f.absolutePath else null
    }

    override suspend fun totalBytes(): Long = withContext(Dispatchers.IO) {
        if (!rootDir.isDirectory) return@withContext 0L
        rootDir.listFiles()?.filter { it.isFile }?.sumOf { it.length() } ?: 0L
    }

    override suspend fun pruneOrphans(referencedHashes: Set<String>): Pair<Int, Long> = withContext(Dispatchers.IO) {
        if (!rootDir.isDirectory) return@withContext 0 to 0L
        var count = 0
        var reclaimed = 0L
        rootDir.listFiles()?.forEach { file ->
            if (!file.isFile) return@forEach
            val name = file.name
            val isStaleTmp = name.contains(".tmp")
            val hash = if (name.endsWith(".bin")) name.removeSuffix(".bin") else null
            if (isStaleTmp || hash == null || hash !in referencedHashes) {
                val len = file.length()
                if (file.delete()) {
                    count++
                    reclaimed += len
                }
            }
        }
        count to reclaimed
    }

    override suspend fun clearAll() = withContext(Dispatchers.IO) {
        if (rootDir.isDirectory) {
            rootDir.listFiles()?.forEach { it.delete() }
        }
    }
}

fun interface OfflineRevisionCheckClient {
    suspend fun fetchLatestRevisionIds(titles: List<String>): Map<String, RemoteRevisionHead>
}

fun interface OfflineMediaFetcher {
    suspend fun fetchBytes(url: String): ByteArray?
}

fun interface NetworkConnectivityChecker {
    fun isOnline(): Boolean
}
