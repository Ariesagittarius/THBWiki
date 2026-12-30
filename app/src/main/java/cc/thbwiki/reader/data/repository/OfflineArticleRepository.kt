package cc.thbwiki.reader.data.repository

import cc.thbwiki.reader.data.local.OfflineArticleEntity
import cc.thbwiki.reader.data.local.OfflineArticleMetadata
import cc.thbwiki.reader.data.local.OfflinePinMode
import cc.thbwiki.reader.data.local.toMetadata
import cc.thbwiki.reader.data.model.ContentOrigin
import cc.thbwiki.reader.data.model.OfflineReadingState
import cc.thbwiki.reader.data.model.RemoteRevisionHead
import cc.thbwiki.reader.data.model.SmwProperty
import cc.thbwiki.reader.data.model.WikiBlock
import cc.thbwiki.reader.data.model.WikiNamespace
import cc.thbwiki.reader.data.model.WikiNamespaceMapper
import cc.thbwiki.reader.data.model.WikiPageSummary
import cc.thbwiki.reader.data.model.WikiSection
import cc.thbwiki.reader.data.model.WikiTargetRef
import cc.thbwiki.reader.data.network.ThbWikiApiClient
import cc.thbwiki.reader.data.parser.WikiDslParsers
import cc.thbwiki.reader.data.parser.WikiHtmlParser
import cc.thbwiki.reader.data.settings.ContentRatingLevel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.security.MessageDigest
import java.util.Locale
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream

@Serializable
data class OfflineSectionDto(
    val index: String,
    val level: Int,
    val title: String,
    val number: String,
    val anchor: String,
    val htmlLevel: Int = level + 1
)

@Serializable
data class OfflineSmwPropertyDto(
    val key: String,
    val values: List<String>
)

@Serializable
data class OfflineSummaryDto(
    val pageId: Int = 0,
    val title: String,
    val displayTitle: String = title,
    val namespace: Int = 0,
    val description: String = "",
    val thumbnailUrl: String? = null,
    val originalImageUrl: String? = null,
    val thumbnailContentRatingName: String = ContentRatingLevel.NONE.name,
    val shortUrl: String? = null,
    val categories: List<String> = emptyList(),
    val hiddenCategories: List<String> = emptyList(),
    val revId: Long = 0L
)

@Serializable
data class OfflineArticlePayload(
    val formatVersion: Int = 2,
    val summary: OfflineSummaryDto,
    val html: String,
    val sections: List<OfflineSectionDto> = emptyList(),
    val smwProperties: List<OfflineSmwPropertyDto> = emptyList(),
    val rawWikitextFallback: String? = null
)

data class OfflineArticleSourceBundle(
    val summary: WikiPageSummary,
    val html: String,
    val sections: List<WikiSection> = emptyList(),
    val smwProperties: List<SmwProperty> = emptyList(),
    val rawWikitextFallback: String? = null
)

sealed interface OfflineSaveResult {
    data class Saved(val metadata: OfflineArticleMetadata) : OfflineSaveResult
    data class RejectedTooLarge(val title: String, val payloadBytes: Long, val maxBytes: Long) : OfflineSaveResult
    data class RejectedQuotaExceeded(val title: String, val projectedBytes: Long, val maxTotalBytes: Long) : OfflineSaveResult
    data class Failed(val title: String, val message: String) : OfflineSaveResult
}

data class OfflineBatchSyncSummary(
    val savedNewCount: Int,
    val updatedCount: Int,
    val skippedUpToDateCount: Int,
    val failedCount: Int
) {
    val savedCount: Int get() = savedNewCount + updatedCount
    val skippedExistingCount: Int get() = skippedUpToDateCount
}

object OfflineArticleCodec {
    private const val MAX_DECOMPRESSED_BYTES = 24 * 1024 * 1024

    val json: Json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    fun encode(payload: OfflineArticlePayload): ByteArray {
        val rawBytes = json.encodeToString(payload).toByteArray(Charsets.UTF_8)
        val baos = ByteArrayOutputStream(minOf(rawBytes.size / 2 + 64, 16 * 1024))
        GZIPOutputStream(baos).use { gzip ->
            gzip.write(rawBytes)
        }
        return baos.toByteArray()
    }

    fun decode(gzipBytes: ByteArray): OfflineArticlePayload {
        require(gzipBytes.isNotEmpty()) { "离线快照数据为空" }
        val baos = ByteArrayOutputStream()
        GZIPInputStream(ByteArrayInputStream(gzipBytes)).use { gzip ->
            val buffer = ByteArray(8192)
            var total = 0
            while (true) {
                val read = gzip.read(buffer)
                if (read < 0) break
                total += read
                require(total <= MAX_DECOMPRESSED_BYTES) { "离线快照解压体积异常超限" }
                baos.write(buffer, 0, read)
            }
        }
        val jsonStr = baos.toByteArray().toString(Charsets.UTF_8)
        return json.decodeFromString(jsonStr)
    }

    fun sha256Hex(bytes: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
        return digest.joinToString("") { "%02x".format(it) }
    }

    fun encodeReadingState(state: OfflineReadingState): String =
        json.encodeToString(state)

    fun decodeReadingState(raw: String?): OfflineReadingState? {
        if (raw.isNullOrBlank()) return null
        return runCatching { json.decodeFromString<OfflineReadingState>(raw) }.getOrNull()
    }
}

/**
 * Decoupled, compact, stateful offline article repository:
 * - Room (`offline_articles`) stores only lightweight metadata, pin mode, content hash,
 *   and per-article reading state JSON (zero BLOBs in SQLite).
 * - Gzipped `action=parse` HTML + sections + SMW snapshots live in `OfflineSnapshotFileStore`
 *   (`filesDir/offline_snapshots/<sha256>.gz`) and re-parse through [WikiHtmlParser] /
 *   [WikiDslParsers] so template renderer upgrades immediately apply to cached snapshots.
 * - Core hero/infobox images are optionally pinned & deduplicated by content hash in
 *   `OfflineMediaPinStore` (`filesDir/offline_media/<sha256>.bin`) under controlled quota.
 * - Supports incremental `revId` verification in batches of up to 50 titles and orphan file GC.
 */
class OfflineArticleRepository(
    private val store: OfflineArticleStore,
    private val snapshotStore: OfflineSnapshotFileStore = InMemoryOfflineSnapshotFileStore(),
    private val mediaPinStore: OfflineMediaPinStore? = null,
    private val api: ThbWikiApiClient? = null,
    private val revisionCheckClient: OfflineRevisionCheckClient? = api?.let { client ->
        OfflineRevisionCheckClient { titles -> client.fetchLatestRevisionIds(titles) }
    },
    private val mediaFetcher: OfflineMediaFetcher? = null,
    val maxSingleArticleBytes: Long = DEFAULT_MAX_SINGLE_ARTICLE_BYTES,
    val maxTotalBytes: Long = DEFAULT_MAX_TOTAL_CACHE_BYTES,
    private val clockMillis: () -> Long = System::currentTimeMillis
) {
    companion object {
        const val DEFAULT_MAX_SINGLE_ARTICLE_BYTES = 4L * 1024L * 1024L
        const val DEFAULT_MAX_TOTAL_CACHE_BYTES = 256L * 1024L * 1024L
        const val REVISION_CHECK_BATCH_SIZE = 50

        fun normalizeTitleKey(rawTitle: String): String =
            WikiTargetRef.normalizePageTitle(WikiTargetRef.parse(rawTitle).pageTitle.ifBlank { rawTitle })

        fun formatByteSize(bytes: Long): String = when {
            bytes < 1024L -> "$bytes B"
            bytes < 1024L * 1024L -> String.format(Locale.US, "%.1f KB", bytes / 1024.0)
            else -> String.format(Locale.US, "%.1f MB", bytes / (1024.0 * 1024.0))
        }
    }

    fun observeOfflineArticles(): Flow<List<OfflineArticleMetadata>> = store.observeAllMetadata()

    fun observeOfflineMetadata(rawTitle: String): Flow<OfflineArticleMetadata?> =
        store.observeMetadataByTitle(normalizeTitleKey(rawTitle))

    fun observeIsOffline(rawTitle: String): Flow<Boolean> =
        store.observeExists(normalizeTitleKey(rawTitle))

    fun observeTotalBytes(): Flow<Long> = store.observeTotalBytes()

    fun observeCount(): Flow<Int> = store.observeCount()

    suspend fun getMetadata(rawTitle: String): OfflineArticleMetadata? {
        val key = normalizeTitleKey(rawTitle)
        if (key.isBlank()) return null
        return store.getByTitle(key)?.toMetadata()
    }

    suspend fun isOfflineSaved(rawTitle: String): Boolean {
        val key = normalizeTitleKey(rawTitle)
        if (key.isBlank()) return false
        val entity = store.getByTitle(key) ?: return false
        return snapshotStore.exists(entity.contentSha256)
    }

    suspend fun getTotalBytes(): Long = store.getTotalBytes()

    suspend fun getMediaTotalBytes(): Long = mediaPinStore?.totalBytes() ?: 0L

    fun resolvePinnedMediaPath(mediaHash: String?): String? =
        mediaPinStore?.resolvePinnedFilePath(mediaHash)

    suspend fun deleteArticle(rawTitle: String): OrphanGcResult {
        val key = normalizeTitleKey(rawTitle)
        if (key.isBlank()) return OrphanGcResult()
        store.deleteByTitle(key)
        return runGarbageCollection()
    }

    suspend fun deleteArticles(rawTitles: List<String>): OrphanGcResult {
        val keys = rawTitles.map(::normalizeTitleKey).filter { it.isNotBlank() }.distinct()
        if (keys.isEmpty()) return OrphanGcResult()
        store.deleteByTitles(keys)
        return runGarbageCollection()
    }

    suspend fun clearAll() {
        store.clearAll()
        snapshotStore.clearAll()
        mediaPinStore?.clearAll()
    }

    suspend fun runGarbageCollection(): OrphanGcResult {
        val activeHashes = store.getAllContentSha256s()
        val (deletedSnapshots, reclaimedSnapBytes) = snapshotStore.pruneOrphans(activeHashes)
        val activeMediaHashes = store.getAllHeroMediaHashes()
        val (deletedMedia, reclaimedMediaBytes) = mediaPinStore?.pruneOrphans(activeMediaHashes) ?: (0 to 0L)
        return OrphanGcResult(
            deletedSnapshotFiles = deletedSnapshots,
            deletedMediaFiles = deletedMedia,
            reclaimedBytes = reclaimedSnapBytes + reclaimedMediaBytes
        )
    }

    suspend fun trimToQuota(targetMaxBytes: Long = maxTotalBytes): OrphanGcResult {
        val all = store.getAll()
        var total = all.sumOf { it.compressedBytes }
        if (total <= targetMaxBytes) {
            return runGarbageCollection()
        }
        // Evict non-manual entries first, then oldest lastAccessedAt
        val candidates = all.sortedWith(
            compareBy<OfflineArticleEntity>(
                { if (OfflinePinMode.fromStored(it.pinMode) == OfflinePinMode.MANUAL) 1 else 0 },
                { it.lastAccessedAt },
                { it.savedAt }
            )
        )
        val toDelete = mutableListOf<String>()
        for (entity in candidates) {
            if (total <= targetMaxBytes) break
            toDelete += entity.normalizedTitle
            total -= entity.compressedBytes
        }
        if (toDelete.isNotEmpty()) {
            store.deleteByTitles(toDelete)
        }
        return runGarbageCollection()
    }

    suspend fun saveReadingState(rawTitle: String, state: OfflineReadingState) {
        val key = normalizeTitleKey(rawTitle)
        if (key.isBlank()) return
        if (!store.exists(key)) return
        val now = clockMillis()
        val jsonStr = OfflineArticleCodec.encodeReadingState(state.copy(updatedAtMs = now))
        store.updateReadingState(key, jsonStr, now)
    }

    suspend fun getReadingState(rawTitle: String): OfflineReadingState? {
        val key = normalizeTitleKey(rawTitle)
        if (key.isBlank()) return null
        val entity = store.getByTitle(key) ?: return null
        return OfflineArticleCodec.decodeReadingState(entity.readingStateJson)
    }

    suspend fun saveFromBundle(
        bundle: OfflineArticleSourceBundle,
        pinMode: OfflinePinMode = OfflinePinMode.MANUAL,
        readingState: OfflineReadingState? = null
    ): OfflineSaveResult {
        val canonicalTitle = normalizeTitleKey(bundle.summary.title)
        if (canonicalTitle.isBlank()) {
            return OfflineSaveResult.Failed(bundle.summary.title, "词条标题为空")
        }
        val payload = OfflineArticlePayload(
            formatVersion = 2,
            summary = OfflineSummaryDto(
                pageId = bundle.summary.pageId,
                title = canonicalTitle,
                displayTitle = bundle.summary.displayTitle.ifBlank { canonicalTitle },
                namespace = bundle.summary.namespace,
                description = bundle.summary.description,
                thumbnailUrl = bundle.summary.thumbnailUrl,
                originalImageUrl = bundle.summary.originalImageUrl,
                thumbnailContentRatingName = bundle.summary.thumbnailContentRating.name,
                shortUrl = bundle.summary.shortUrl,
                categories = bundle.summary.categories,
                hiddenCategories = bundle.summary.hiddenCategories,
                revId = bundle.summary.revId
            ),
            html = bundle.html,
            sections = bundle.sections.map { sec ->
                OfflineSectionDto(
                    index = sec.index,
                    level = sec.level,
                    title = sec.title,
                    number = sec.number,
                    anchor = sec.anchor,
                    htmlLevel = sec.htmlLevel
                )
            },
            smwProperties = bundle.smwProperties.map { prop ->
                OfflineSmwPropertyDto(
                    key = prop.key,
                    values = prop.values
                )
            },
            rawWikitextFallback = bundle.rawWikitextFallback
        )

        val (compressed, sha256) = withContext(Dispatchers.Default) {
            val bytes = OfflineArticleCodec.encode(payload)
            bytes to OfflineArticleCodec.sha256Hex(bytes)
        }
        val compressedSize = compressed.size.toLong()
        if (compressedSize > maxSingleArticleBytes) {
            return OfflineSaveResult.RejectedTooLarge(
                title = canonicalTitle,
                payloadBytes = compressedSize,
                maxBytes = maxSingleArticleBytes
            )
        }

        val existing = store.getByTitle(canonicalTitle)
        val existingBytes = existing?.compressedBytes ?: 0L
        val currentTotal = store.getTotalBytes()
        val projectedTotal = (currentTotal - existingBytes).coerceAtLeast(0L) + compressedSize
        if (projectedTotal > maxTotalBytes) {
            return OfflineSaveResult.RejectedQuotaExceeded(
                title = canonicalTitle,
                projectedBytes = projectedTotal,
                maxTotalBytes = maxTotalBytes
            )
        }

        val writtenBytes = snapshotStore.writeSnapshot(sha256, compressed)

        val pinnedMediaHash = resolveAndPinHeroMedia(bundle, existing)
        val effectivePinMode = if (existing != null &&
            OfflinePinMode.fromStored(existing.pinMode) == OfflinePinMode.MANUAL
        ) {
            OfflinePinMode.MANUAL
        } else {
            pinMode
        }
        val effectiveReadingStateJson = when {
            readingState != null -> OfflineArticleCodec.encodeReadingState(readingState)
            existing != null -> existing.readingStateJson
            else -> ""
        }

        val now = clockMillis()
        val entity = OfflineArticleEntity(
            normalizedTitle = canonicalTitle,
            pageId = payload.summary.pageId,
            revId = payload.summary.revId,
            displayTitle = payload.summary.displayTitle,
            namespace = payload.summary.namespace,
            description = payload.summary.description,
            thumbnailUrl = payload.summary.thumbnailUrl,
            heroMediaHash = pinnedMediaHash,
            savedAt = now,
            lastAccessedAt = now,
            contentSha256 = sha256,
            compressedBytes = writtenBytes,
            pinMode = effectivePinMode.name,
            readingStateJson = effectiveReadingStateJson
        )
        store.upsert(entity)

        if (existing != null && (existing.contentSha256 != sha256 || existing.heroMediaHash != pinnedMediaHash)) {
            runGarbageCollection()
        }

        return OfflineSaveResult.Saved(entity.toMetadata())
    }

    private suspend fun resolveAndPinHeroMedia(
        bundle: OfflineArticleSourceBundle,
        existing: OfflineArticleEntity?
    ): String? {
        val pinStore = mediaPinStore ?: return existing?.heroMediaHash
        val fetcher = mediaFetcher ?: return existing?.heroMediaHash
        if (bundle.summary.thumbnailContentRating.isRestricted) return null
        val heroUrl = bundle.summary.thumbnailUrl?.takeIf { it.isNotBlank() }
            ?: bundle.summary.originalImageUrl?.takeIf { it.isNotBlank() }
            ?: return null

        if (existing?.thumbnailUrl == heroUrl &&
            !existing.heroMediaHash.isNullOrBlank() &&
            pinStore.resolvePinnedFilePath(existing.heroMediaHash) != null
        ) {
            return existing.heroMediaHash
        }

        return runCatching {
            val bytes = fetcher.fetchBytes(heroUrl)
            if (bytes != null && bytes.isNotEmpty() && bytes.size <= FileOfflineMediaPinStore.MAX_SINGLE_MEDIA_BYTES) {
                pinStore.pinBytes(bytes)
            } else {
                existing?.heroMediaHash
            }
        }.getOrElse { existing?.heroMediaHash }
    }

    suspend fun saveArticleFromNetwork(
        rawTitle: String,
        pinMode: OfflinePinMode = OfflinePinMode.MANUAL,
        cachedBundleProvider: ((String) -> OfflineArticleSourceBundle?)? = null,
        readingState: OfflineReadingState? = null
    ): OfflineSaveResult = coroutineScope {
        val normalized = normalizeTitleKey(rawTitle)
        if (normalized.isBlank()) {
            return@coroutineScope OfflineSaveResult.Failed(rawTitle, "词条标题为空")
        }
        cachedBundleProvider?.invoke(normalized)?.let { cachedBundle ->
            return@coroutineScope saveFromBundle(
                bundle = cachedBundle,
                pinMode = pinMode,
                readingState = readingState
            )
        }
        val client = api
            ?: return@coroutineScope OfflineSaveResult.Failed(normalized, "离线服务未绑定网络客户端")

        return@coroutineScope try {
            val summaryDeferred = async {
                runCatching { client.fetchPageSummaries(listOf(normalized), thumbSize = 600).firstOrNull() }.getOrNull()
            }
            val parseDeferred = async { client.fetchFullPageParse(normalized) }
            val smwDeferred = async { runCatching { client.fetchSmwProperties(normalized) }.getOrDefault(emptyList()) }

            val initialSummary = summaryDeferred.await()
            val parse = parseDeferred.await()
            val canonicalTitle = parse.title.ifBlank { initialSummary?.title ?: normalized }
            val smw = if (canonicalTitle.equals(normalized, ignoreCase = true)) {
                smwDeferred.await()
            } else {
                smwDeferred.cancel()
                runCatching { client.fetchSmwProperties(canonicalTitle) }.getOrDefault(emptyList())
            }
            val nsId = initialSummary?.namespace ?: WikiNamespaceMapper.resolveNamespaceId(canonicalTitle)
            val summary = (initialSummary ?: WikiPageSummary(
                pageId = parse.pageId,
                title = canonicalTitle,
                displayTitle = parse.displayTitle,
                namespace = nsId,
                categories = parse.categories,
                hiddenCategories = parse.hiddenCategories,
                revId = parse.revId
            )).copy(
                pageId = if ((initialSummary?.pageId ?: 0) > 0) initialSummary!!.pageId else parse.pageId,
                title = canonicalTitle,
                displayTitle = parse.displayTitle.ifBlank { initialSummary?.displayTitle ?: canonicalTitle },
                namespace = nsId,
                categories = parse.categories.ifEmpty { initialSummary?.categories.orEmpty() },
                hiddenCategories = parse.hiddenCategories,
                revId = if ((initialSummary?.revId ?: 0L) > 0L) initialSummary!!.revId else parse.revId
            )

            val rawFallback = if (
                parse.html.isBlank() &&
                nsId in setOf(WikiNamespace.OMAKETXT.id, WikiNamespace.DIALOGUE.id, WikiNamespace.LYRICS.id)
            ) {
                runCatching { client.fetchRawWikitext(canonicalTitle).second }.getOrNull()
            } else {
                null
            }

            saveFromBundle(
                bundle = OfflineArticleSourceBundle(
                    summary = summary,
                    html = parse.html,
                    sections = parse.sections,
                    smwProperties = smw,
                    rawWikitextFallback = rawFallback
                ),
                pinMode = pinMode,
                readingState = readingState
            )
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            OfflineSaveResult.Failed(normalized, t.message ?: "网络请求失败")
        }
    }

    /**
     * Batch-checks latest remote `revId` for up to 50 titles per API request via
     * `action=query&prop=revisions&rvprop=ids`.
     */
    suspend fun checkRevisionUpdates(rawTitles: List<String>): Map<String, RemoteRevisionHead> {
        val checker = revisionCheckClient ?: return emptyMap()
        val normalized = rawTitles.map(::normalizeTitleKey).filter { it.isNotBlank() }.distinct()
        if (normalized.isEmpty()) return emptyMap()
        val merged = LinkedHashMap<String, RemoteRevisionHead>()
        for (batch in normalized.chunked(REVISION_CHECK_BATCH_SIZE)) {
            val batchRes = checker.fetchLatestRevisionIds(batch)
            merged.putAll(batchRes)
        }
        return merged
    }

    /**
     * One-click incremental sync for favorites:
     * 1. Batch-queries remote `revId`s (50 titles/request).
     * 2. Skips already up-to-date entries (`remote.revId <= local.revId` when local exists).
     * 3. Only downloads missing entries or entries whose `remote.revId > local.revId`.
     */
    suspend fun syncFavoritesIncremental(
        favoriteTitles: List<String>,
        pinMode: OfflinePinMode = OfflinePinMode.FAVORITE_AUTO,
        cachedBundleProvider: ((String) -> OfflineArticleSourceBundle?)? = null,
        onProgress: ((completed: Int, total: Int) -> Unit)? = null
    ): OfflineBatchSyncSummary {
        val normalizedTitles = favoriteTitles.map(::normalizeTitleKey).filter { it.isNotBlank() }.distinct()
        if (normalizedTitles.isEmpty()) {
            return OfflineBatchSyncSummary(0, 0, 0, 0)
        }
        val remoteHeads = runCatching { checkRevisionUpdates(normalizedTitles) }.getOrDefault(emptyMap())
        var savedNew = 0
        var updated = 0
        var skipped = 0
        var failed = 0
        val total = normalizedTitles.size

        normalizedTitles.forEachIndexed { index, title ->
            val local = store.getByTitle(title)
            val localSnapshotExists = local != null && snapshotStore.exists(local.contentSha256)
            val remote = remoteHeads[title]

            val needsDownload = when {
                local == null || !localSnapshotExists -> true
                remote == null || remote.missing || remote.revId <= 0L -> false
                remote.revId > local.revId -> true
                else -> false
            }

            if (!needsDownload) {
                skipped++
            } else {
                when (saveArticleFromNetwork(title, pinMode = pinMode, cachedBundleProvider = cachedBundleProvider)) {
                    is OfflineSaveResult.Saved -> {
                        if (local != null && localSnapshotExists) updated++ else savedNew++
                    }
                    else -> failed++
                }
            }
            onProgress?.invoke(index + 1, total)
        }
        if (savedNew > 0 || updated > 0) {
            runGarbageCollection()
        }
        return OfflineBatchSyncSummary(
            savedNewCount = savedNew,
            updatedCount = updated,
            skippedUpToDateCount = skipped,
            failedCount = failed
        )
    }

    /**
     * Checks all currently saved offline articles in batches of 50 and incrementally re-downloads
     * only those whose remote `revId` has advanced.
     */
    suspend fun syncOutdatedOfflineArticles(
        cachedBundleProvider: ((String) -> OfflineArticleSourceBundle?)? = null,
        onProgress: ((completed: Int, total: Int) -> Unit)? = null
    ): OfflineBatchSyncSummary {
        val existing = store.getAll()
        if (existing.isEmpty()) return OfflineBatchSyncSummary(0, 0, 0, 0)
        val remoteHeads = runCatching {
            checkRevisionUpdates(existing.map { it.normalizedTitle })
        }.getOrDefault(emptyMap())

        var updated = 0
        var skipped = 0
        var failed = 0
        val total = existing.size

        existing.forEachIndexed { index, entity ->
            val remote = remoteHeads[entity.normalizedTitle]
            val isOutdated = remote != null && !remote.missing && remote.revId > entity.revId && remote.revId > 0L
            if (!isOutdated && snapshotStore.exists(entity.contentSha256)) {
                skipped++
            } else {
                when (
                    saveArticleFromNetwork(
                        rawTitle = entity.normalizedTitle,
                        pinMode = OfflinePinMode.fromStored(entity.pinMode),
                        cachedBundleProvider = cachedBundleProvider
                    )
                ) {
                    is OfflineSaveResult.Saved -> updated++
                    else -> failed++
                }
            }
            onProgress?.invoke(index + 1, total)
        }
        if (updated > 0) {
            runGarbageCollection()
        }
        return OfflineBatchSyncSummary(
            savedNewCount = 0,
            updatedCount = updated,
            skippedUpToDateCount = skipped,
            failedCount = failed
        )
    }

    suspend fun cacheMissingFavorites(
        favoriteTitles: List<String>,
        cachedBundleProvider: ((String) -> OfflineArticleSourceBundle?)? = null,
        onProgress: ((completed: Int, total: Int) -> Unit)? = null
    ): OfflineBatchSyncSummary = syncFavoritesIncremental(
        favoriteTitles = favoriteTitles,
        pinMode = OfflinePinMode.FAVORITE_AUTO,
        cachedBundleProvider = cachedBundleProvider,
        onProgress = onProgress
    )

    suspend fun loadOfflineArticle(
        rawTitle: String,
        explicitFragment: String? = null,
        markAsStale: Boolean = false
    ): LoadedArticle? {
        val key = normalizeTitleKey(rawTitle)
        if (key.isBlank()) return null
        val entity = store.getByTitle(key) ?: return null
        val compressedBytes = snapshotStore.readSnapshot(entity.contentSha256) ?: return null

        val payload = withContext(Dispatchers.Default) {
            runCatching { OfflineArticleCodec.decode(compressedBytes) }.getOrNull()
        } ?: return null

        store.touchLastAccessed(key, clockMillis())
        val restoredState = OfflineArticleCodec.decodeReadingState(entity.readingStateJson)
        val pinnedHeroPath = mediaPinStore?.resolvePinnedFilePath(entity.heroMediaHash)

        val rating = ContentRatingLevel.entries.firstOrNull {
            it.name == payload.summary.thumbnailContentRatingName
        } ?: ContentRatingLevel.NONE
        val effectiveRevId = payload.summary.revId.takeIf { it > 0L } ?: entity.revId
        val summary = WikiPageSummary(
            pageId = payload.summary.pageId.takeIf { it > 0 } ?: entity.pageId,
            title = payload.summary.title.ifBlank { entity.normalizedTitle },
            displayTitle = payload.summary.displayTitle.ifBlank { entity.displayTitle },
            namespace = payload.summary.namespace,
            description = payload.summary.description.ifBlank { entity.description },
            thumbnailUrl = payload.summary.thumbnailUrl ?: entity.thumbnailUrl,
            originalImageUrl = payload.summary.originalImageUrl,
            thumbnailContentRating = rating,
            shortUrl = payload.summary.shortUrl,
            categories = payload.summary.categories,
            hiddenCategories = payload.summary.hiddenCategories,
            revId = effectiveRevId
        )
        val ns = WikiNamespace.fromId(summary.namespace)
        val origin = if (markAsStale) ContentOrigin.OFFLINE_STALE else ContentOrigin.OFFLINE_SNAPSHOT

        if (payload.html.isNotBlank()) {
            val apiSections = payload.sections.map { sec ->
                WikiSection(
                    index = sec.index,
                    level = sec.level,
                    title = sec.title,
                    number = sec.number,
                    anchor = sec.anchor,
                    htmlLevel = sec.htmlLevel
                )
            }
            val parsedPage = WikiHtmlParser.parse(
                html = payload.html,
                apiSections = apiSections
            )
            val rawSections = parsedPage.tocSections.ifEmpty { apiSections }
            val effectiveTocSections = parsedPage.tocMaxLevel?.let { maxLvl ->
                rawSections.filter { it.htmlLevel <= maxLvl }.ifEmpty { rawSections }
            } ?: rawSections
            val smw = payload.smwProperties.map { SmwProperty(key = it.key, values = it.values) }
            return LoadedArticle(
                summary = summary,
                namespace = ns,
                sections = effectiveTocSections,
                leadBlocks = parsedPage.leadBlocks,
                parsedSections = parsedPage.sections,
                navboxes = parsedPage.navboxes,
                footnotes = parsedPage.footnotes,
                anchorTargets = parsedPage.anchorTargets,
                smwProperties = smw,
                initialAnchor = explicitFragment ?: restoredState?.activeTocAnchor,
                tocMaxLevel = parsedPage.tocMaxLevel,
                contentOrigin = origin,
                revId = effectiveRevId,
                isOfflineSnapshot = true,
                offlineSavedAtMs = entity.savedAt,
                offlinePinnedHeroPath = pinnedHeroPath,
                restoredReadingState = restoredState
            )
        }

        val rawDsl = payload.rawWikitextFallback
        if (!rawDsl.isNullOrBlank()) {
            return withContext(Dispatchers.Default) {
                when (ns) {
                    WikiNamespace.DIALOGUE -> if (WikiDslParsers.isDialogueDsl(rawDsl)) {
                        LoadedArticle(
                            summary = summary,
                            namespace = ns,
                            dialogueDoc = WikiDslParsers.parseDialogue(summary.displayTitle, rawDsl),
                            initialAnchor = explicitFragment ?: restoredState?.activeTocAnchor,
                            contentOrigin = origin,
                            revId = effectiveRevId,
                            isOfflineSnapshot = true,
                            offlineSavedAtMs = entity.savedAt,
                            offlinePinnedHeroPath = pinnedHeroPath,
                            restoredReadingState = restoredState
                        )
                    } else null

                    WikiNamespace.LYRICS -> if (WikiDslParsers.isLyricsDsl(rawDsl)) {
                        LoadedArticle(
                            summary = summary,
                            namespace = ns,
                            lyricsDoc = WikiDslParsers.parseLyrics(summary.displayTitle, rawDsl),
                            initialAnchor = explicitFragment ?: restoredState?.activeTocAnchor,
                            contentOrigin = origin,
                            revId = effectiveRevId,
                            isOfflineSnapshot = true,
                            offlineSavedAtMs = entity.savedAt,
                            offlinePinnedHeroPath = pinnedHeroPath,
                            restoredReadingState = restoredState
                        )
                    } else null

                    WikiNamespace.OMAKETXT -> if (WikiDslParsers.isOmakeDsl(rawDsl)) {
                        LoadedArticle(
                            summary = summary,
                            namespace = ns,
                            omakeDoc = WikiDslParsers.parseOmake(summary.displayTitle, rawDsl),
                            initialAnchor = explicitFragment ?: restoredState?.activeTocAnchor,
                            contentOrigin = origin,
                            revId = effectiveRevId,
                            isOfflineSnapshot = true,
                            offlineSavedAtMs = entity.savedAt,
                            offlinePinnedHeroPath = pinnedHeroPath,
                            restoredReadingState = restoredState
                        )
                    } else null

                    else -> null
                }
            }
        }

        return null
    }
}
