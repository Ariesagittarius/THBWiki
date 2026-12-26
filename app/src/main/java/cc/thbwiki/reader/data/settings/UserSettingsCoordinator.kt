package cc.thbwiki.reader.data.settings

import cc.thbwiki.reader.data.auth.AuthSessionState
import cc.thbwiki.reader.data.local.ReaderPreferences
import cc.thbwiki.reader.data.network.MediaWikiApiException
import cc.thbwiki.reader.data.network.NetworkErrorFormatter
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Dual-track settings coordinator bridging local device preferences ([localPreferences]) and
 * MediaWiki remote account preferences ([gateway]), exposing read-only domain projections so
 * feature screens never couple directly to raw MediaWiki option keys.
 *
 * Consistency & safety guarantees:
 * - Automatically fetches `userinfo.options` on login and caches snapshots keyed by `userId`.
 * - Immediately wipes previous user's in-memory and persisted remote snapshot on logout or
 *   account switch to prevent cross-account leakage.
 * - Optimistic UI updates with 500ms debounced batch `action=options` writes and automatic
 *   rollback to the last server-confirmed state on failure, notifying UI via [syncErrors].
 */
class UserSettingsCoordinator(
    private val gateway: WikiAccountPreferencesGateway,
    private val authSessionState: StateFlow<AuthSessionState>,
    val localPreferences: ReaderPreferences? = null,
    private val snapshotStore: RemoteOptionsSnapshotStore = InMemoryRemoteOptionsSnapshotStore(),
    private val customPrefsCodec: RemotePrefsSectionCodec<ThbCustomPrefsSnapshot> = ThbCustomPrefsAdapter,
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
    private val debounceMs: Long = DEFAULT_DEBOUNCE_MS,
    private val clockMs: () -> Long = { System.currentTimeMillis() }
) {
    companion object {
        const val DEFAULT_DEBOUNCE_MS = 500L
    }

    private val stateLock = Any()
    private val writeMutex = Mutex()
    private val pullMutex = Mutex()

    private var activeUserId: Int? = null
    private var confirmedOptions: Map<String, String?> = emptyMap()
    private val pendingChanges = LinkedHashMap<String, String?>()
    private var inFlightChanges: Map<String, String?> = emptyMap()
    private var lastFailedChanges: Map<String, String?> = emptyMap()

    private var debounceJob: Job? = null
    private var pullJob: Job? = null
    private var pushJob: Job? = null

    private val _editorDefaults = MutableStateFlow(EditorDefaultsSnapshot())
    val editorDefaults: StateFlow<EditorDefaultsSnapshot> = _editorDefaults.asStateFlow()

    private val _feedDefaults = MutableStateFlow(FeedDefaultsSnapshot())
    val feedDefaults: StateFlow<FeedDefaultsSnapshot> = _feedDefaults.asStateFlow()

    private val _customPrefs = MutableStateFlow(customPrefsCodec.defaultSnapshot)
    val customPrefs: StateFlow<ThbCustomPrefsSnapshot> = _customPrefs.asStateFlow()

    private val _contentRatingPolicy = MutableStateFlow(customPrefsCodec.defaultSnapshot.contentRating)
    val contentRatingPolicy: StateFlow<ContentRatingPolicy> = _contentRatingPolicy.asStateFlow()

    private val _selectedAchievementTitleKey = MutableStateFlow(
        customPrefsCodec.defaultSnapshot.selectedAchievementTitleKey
    )
    val selectedAchievementTitleKey: StateFlow<String> = _selectedAchievementTitleKey.asStateFlow()

    private val _resolvedAchievementTitleDisplay = MutableStateFlow<String?>(null)
    val resolvedAchievementTitleDisplay: StateFlow<String?> =
        _resolvedAchievementTitleDisplay.asStateFlow()

    private val _readingDisplayDefaults = MutableStateFlow(
        ReadingDisplayDefaultsSnapshot(contentRating = customPrefsCodec.defaultSnapshot.contentRating)
    )
    val readingDisplayDefaults: StateFlow<ReadingDisplayDefaultsSnapshot> =
        _readingDisplayDefaults.asStateFlow()

    private val _accountSyncState = MutableStateFlow<AccountSettingsSyncState>(
        AccountSettingsSyncState.LoggedOut
    )
    val accountSyncState: StateFlow<AccountSettingsSyncState> = _accountSyncState.asStateFlow()

    private val _syncErrors = MutableSharedFlow<SettingsSyncErrorEvent>(extraBufferCapacity = 8)
    val syncErrors: SharedFlow<SettingsSyncErrorEvent> = _syncErrors.asSharedFlow()

    init {
        scope.launch {
            authSessionState.collect { session ->
                handleAuthSessionChange(session)
            }
        }
    }

    // --- Typed Phase 1 remote preference mutators ---

    fun setMinorDefault(enabled: Boolean): Boolean =
        updateOption(WikiOptionCatalog.MINOR_DEFAULT, enabled)

    fun setForceEditSummary(enabled: Boolean): Boolean =
        updateOption(WikiOptionCatalog.FORCE_EDIT_SUMMARY, enabled)

    fun setUseEditWarning(enabled: Boolean): Boolean =
        updateOption(WikiOptionCatalog.USE_EDIT_WARNING, enabled)

    fun setEditFont(font: WikiEditFont): Boolean =
        updateOption(WikiOptionCatalog.EDIT_FONT, font)

    fun setRecentChangesDays(days: Int): Boolean =
        updateOption(WikiOptionCatalog.RC_DAYS, days)

    fun setRecentChangesLimit(limit: Int): Boolean =
        updateOption(WikiOptionCatalog.RC_LIMIT, limit)

    fun setRecentChangesHideMinor(hide: Boolean): Boolean =
        updateOption(WikiOptionCatalog.RC_HIDE_MINOR, hide)

    fun setWatchlistDays(days: Int): Boolean =
        updateOption(WikiOptionCatalog.WATCHLIST_DAYS, days)

    fun setWatchlistLimit(limit: Int): Boolean =
        updateOption(WikiOptionCatalog.WATCHLIST_LIMIT, limit)

    fun setWatchlistHideMinor(hide: Boolean): Boolean =
        updateOption(WikiOptionCatalog.WATCHLIST_HIDE_MINOR, hide)

    fun setShowHiddenCategories(show: Boolean): Boolean =
        updateOption(WikiOptionCatalog.SHOW_HIDDEN_CATS, show)

    // --- Typed Phase 2 THBWiki custom extension mutators ---

    fun setShowR15(show: Boolean): Boolean =
        updateOption(ThbCustomOptionCatalog.CR_ALLOW_R15, show)

    fun setShowR18(show: Boolean): Boolean =
        updateOption(ThbCustomOptionCatalog.CR_ALLOW_R18, show)

    fun setShowR18G(show: Boolean): Boolean =
        updateOption(ThbCustomOptionCatalog.CR_ALLOW_R18G, show)

    fun setSelectedAchievementTitle(
        titleKey: String,
        displayName: String? = null
    ): Boolean {
        val cleanKey = titleKey.trim()
        val accepted = updateOption(ThbCustomOptionCatalog.ACHIEV_TITLE, cleanKey)
        if (accepted) {
            _resolvedAchievementTitleDisplay.value = when {
                cleanKey.isBlank() -> ""
                !displayName.isNullOrBlank() -> displayName.trim()
                else -> _resolvedAchievementTitleDisplay.value
            }
        }
        return accepted
    }

    fun updateResolvedAchievementTitleDisplay(displayName: String?) {
        val normalized = displayName?.trim()?.takeIf { it.isNotBlank() }
        synchronized(stateLock) {
            if (activeUserId == null) {
                _resolvedAchievementTitleDisplay.value = null
            } else {
                _resolvedAchievementTitleDisplay.value = normalized
            }
        }
    }

    /**
     * Applies an optimistic update for [descriptor] immediately in memory, coalesces multiple
     * edits within [debounceMs] into a single `action=options` request, and automatically rolls
     * back to the last server-confirmed state if the remote write fails.
     *
     * Returns `true` if the update was accepted (authenticated), or `false` when logged out.
     */
    fun <T> updateOption(descriptor: WikiOptionDescriptor<T>, value: T): Boolean {
        val coerced = descriptor.coerce(value)
        val encoded = descriptor.encode(coerced)
        val expectedUserId: Int
        val shouldScheduleFlush: Boolean

        synchronized(stateLock) {
            val uid = activeUserId ?: return false
            expectedUserId = uid
            val key = descriptor.remoteKey
            val currentConfirmedMatches = descriptor.decodeFrom(confirmedOptions) == coerced
            val isKeyInFlight = inFlightChanges.containsKey(key)

            if (currentConfirmedMatches && !isKeyInFlight) {
                pendingChanges.remove(key)
            } else {
                pendingChanges[key] = encoded
            }
            // User explicitly initiated a new edit on this key, superseding any earlier failure.
            if (lastFailedChanges.containsKey(key)) {
                lastFailedChanges = lastFailedChanges - key
            }

            recomputeProjectionsLocked()
            shouldScheduleFlush = pendingChanges.isNotEmpty()
            if (!shouldScheduleFlush) {
                debounceJob?.cancel()
                debounceJob = null
            }
        }

        if (shouldScheduleFlush) {
            scheduleDebouncedFlush(expectedUserId)
        }
        return true
    }

    /**
     * Triggers an immediate manual refresh of remote options for the signed-in account.
     */
    fun refreshRemoteOptions(emitErrorOnFailure: Boolean = true) {
        val uid = synchronized(stateLock) { activeUserId } ?: return
        launchRemotePull(userId = uid, emitErrorOnFailure = emitErrorOnFailure)
    }

    /**
     * Retries the most recently failed option batch, or falls back to refreshing remote options
     * if the last failure was a read failure.
     */
    fun retryLastFailedUpdate() {
        val uid: Int
        val toRetry: Map<String, String?>
        synchronized(stateLock) {
            uid = activeUserId ?: return
            toRetry = lastFailedChanges
            if (toRetry.isNotEmpty()) {
                for ((k, v) in toRetry) {
                    if (!pendingChanges.containsKey(k)) {
                        pendingChanges[k] = v
                    }
                }
                lastFailedChanges = emptyMap()
                recomputeProjectionsLocked()
                debounceJob?.cancel()
                debounceJob = null
            }
        }
        if (toRetry.isNotEmpty()) {
            launchFlush(expectedUserId = uid)
        } else {
            launchRemotePull(userId = uid, emitErrorOnFailure = true)
        }
    }

    private suspend fun handleAuthSessionChange(session: AuthSessionState) {
        when (session) {
            is AuthSessionState.LoggedIn -> {
                val nextUserId = session.user.userId
                val previousUserId = synchronized(stateLock) { activeUserId }
                if (previousUserId == nextUserId) {
                    return
                }
                if (previousUserId != null) {
                    resetAccountStateLocked(nextUserId = nextUserId)
                    // Wipe the previous account's persisted snapshot before hydrating the next user.
                    snapshotStore.clearAll()
                } else {
                    synchronized(stateLock) {
                        activeUserId = nextUserId
                    }
                }

                // Hydrate cached snapshot for this exact userId if available.
                val cached = runCatching { snapshotStore.read(nextUserId) }.getOrNull()
                synchronized(stateLock) {
                    if (activeUserId != nextUserId) return
                    if (cached != null) {
                        confirmedOptions = LinkedHashMap(cached)
                        recomputeProjectionsLocked()
                    }
                    _accountSyncState.value = AccountSettingsSyncState.Syncing(
                        userId = nextUserId,
                        isSaving = false
                    )
                }
                launchRemotePull(userId = nextUserId, emitErrorOnFailure = false)
            }

            is AuthSessionState.LoggedOut -> {
                resetAccountStateLocked(nextUserId = null)
                snapshotStore.clearAll()
            }

            is AuthSessionState.LoggingIn -> {
                // Keep existing state until login resolves.
            }

            is AuthSessionState.Error -> {
                val hadUser = synchronized(stateLock) { activeUserId != null }
                if (hadUser) {
                    resetAccountStateLocked(nextUserId = null)
                    snapshotStore.clearAll()
                }
            }
        }
    }

    private fun resetAccountStateLocked(nextUserId: Int?) {
        synchronized(stateLock) {
            debounceJob?.cancel()
            debounceJob = null
            pullJob?.cancel()
            pullJob = null
            pushJob?.cancel()
            pushJob = null

            activeUserId = nextUserId
            confirmedOptions = emptyMap()
            pendingChanges.clear()
            inFlightChanges = emptyMap()
            lastFailedChanges = emptyMap()
            _resolvedAchievementTitleDisplay.value = null
            recomputeProjectionsLocked()
            _accountSyncState.value = if (nextUserId == null) {
                AccountSettingsSyncState.LoggedOut
            } else {
                AccountSettingsSyncState.Syncing(userId = nextUserId, isSaving = false)
            }
        }
    }

    private fun launchRemotePull(userId: Int, emitErrorOnFailure: Boolean) {
        val job = scope.launch {
            pullMutex.withLock {
                val stillActive = synchronized(stateLock) {
                    if (activeUserId != userId) {
                        false
                    } else {
                        _accountSyncState.value = AccountSettingsSyncState.Syncing(
                            userId = userId,
                            isSaving = false
                        )
                        true
                    }
                }
                if (!stillActive) return@withLock

                try {
                    val fetched = gateway.fetchUserOptions()
                    val accepted = synchronized(stateLock) {
                        if (activeUserId != userId) {
                            false
                        } else {
                            confirmedOptions = LinkedHashMap(fetched)
                            recomputeProjectionsLocked()
                            if (pendingChanges.isEmpty() && inFlightChanges.isEmpty()) {
                                _accountSyncState.value = AccountSettingsSyncState.Synced(
                                    userId = userId,
                                    syncedAtMs = clockMs()
                                )
                            }
                            true
                        }
                    }
                    if (accepted) {
                        snapshotStore.write(userId, fetched)
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Throwable) {
                    val isSessionExpired = e is MediaWikiApiException && (
                        e.code.equals("notloggedin", ignoreCase = true) ||
                            e.code.equals("assertuserfailed", ignoreCase = true)
                        )
                    val friendly = NetworkErrorFormatter.format(e, "拉取账号设置").toCompactMessage()
                    val shouldEmit = synchronized(stateLock) {
                        if (activeUserId != userId) {
                            false
                        } else if (isSessionExpired) {
                            false
                        } else {
                            _accountSyncState.value = AccountSettingsSyncState.Error(
                                userId = userId,
                                message = friendly,
                                isWriteFailure = false
                            )
                            emitErrorOnFailure
                        }
                    }
                    if (shouldEmit) {
                        _syncErrors.tryEmit(
                            SettingsSyncErrorEvent(
                                message = friendly,
                                canRetry = true,
                                isWriteFailure = false,
                                timestampMs = clockMs()
                            )
                        )
                    }
                }
            }
        }
        synchronized(stateLock) {
            pullJob?.cancel()
            pullJob = job
        }
    }

    private fun scheduleDebouncedFlush(expectedUserId: Int) {
        synchronized(stateLock) {
            debounceJob?.cancel()
            debounceJob = scope.launch {
                if (debounceMs > 0L) {
                    delay(debounceMs)
                }
                flushPendingChanges(expectedUserId)
            }
        }
    }

    private fun launchFlush(expectedUserId: Int) {
        val job = scope.launch {
            flushPendingChanges(expectedUserId)
        }
        synchronized(stateLock) {
            pushJob = job
        }
    }

    private suspend fun flushPendingChanges(expectedUserId: Int) {
        writeMutex.withLock {
            while (true) {
                val batch: Map<String, String?> = synchronized(stateLock) {
                    if (activeUserId != expectedUserId || pendingChanges.isEmpty()) {
                        return@withLock
                    }
                    val snapshot = LinkedHashMap(pendingChanges)
                    pendingChanges.clear()
                    inFlightChanges = snapshot
                    _accountSyncState.value = AccountSettingsSyncState.Syncing(
                        userId = expectedUserId,
                        isSaving = true
                    )
                    snapshot
                }

                try {
                    gateway.updateUserOptions(batch)
                    val updatedConfirmed: Map<String, String?>? = synchronized(stateLock) {
                        if (activeUserId != expectedUserId) {
                            null
                        } else {
                            val merged = LinkedHashMap(confirmedOptions)
                            merged.putAll(batch)
                            confirmedOptions = merged
                            inFlightChanges = emptyMap()
                            lastFailedChanges = emptyMap()
                            recomputeProjectionsLocked()
                            if (pendingChanges.isEmpty()) {
                                _accountSyncState.value = AccountSettingsSyncState.Synced(
                                    userId = expectedUserId,
                                    syncedAtMs = clockMs()
                                )
                            }
                            merged.toMap()
                        }
                    }
                    if (updatedConfirmed != null) {
                        snapshotStore.write(expectedUserId, updatedConfirmed)
                    }
                } catch (e: CancellationException) {
                    synchronized(stateLock) {
                        if (activeUserId == expectedUserId && inFlightChanges == batch) {
                            inFlightChanges = emptyMap()
                            recomputeProjectionsLocked()
                        }
                    }
                    throw e
                } catch (e: Throwable) {
                    val isSessionExpired = e is MediaWikiApiException && (
                        e.code.equals("notloggedin", ignoreCase = true) ||
                            e.code.equals("assertuserfailed", ignoreCase = true)
                        )
                    val friendly = NetworkErrorFormatter.format(e, "同步账号设置").toCompactMessage()
                    val shouldNotify = synchronized(stateLock) {
                        if (activeUserId != expectedUserId) {
                            false
                        } else {
                            // Roll back failed in-flight changes back to last confirmed state
                            // (while preserving any newer edits queued in pendingChanges).
                            inFlightChanges = emptyMap()
                            if (!isSessionExpired) {
                                lastFailedChanges = batch
                                _accountSyncState.value = AccountSettingsSyncState.Error(
                                    userId = expectedUserId,
                                    message = friendly,
                                    isWriteFailure = true
                                )
                            }
                            recomputeProjectionsLocked()
                            !isSessionExpired
                        }
                    }
                    if (shouldNotify) {
                        _syncErrors.tryEmit(
                            SettingsSyncErrorEvent(
                                message = friendly,
                                canRetry = true,
                                failedKeys = batch.keys,
                                isWriteFailure = true,
                                timestampMs = clockMs()
                            )
                        )
                    }
                    return@withLock
                }
            }
        }
    }

    private fun recomputeProjectionsLocked() {
        val effective: Map<String, String?> = if (activeUserId == null) {
            emptyMap()
        } else {
            LinkedHashMap<String, String?>(confirmedOptions.size + inFlightChanges.size + pendingChanges.size).apply {
                putAll(confirmedOptions)
                putAll(inFlightChanges)
                putAll(pendingChanges)
            }
        }
        val customSnapshot = customPrefsCodec.decode(effective)
        _customPrefs.value = customSnapshot
        _contentRatingPolicy.value = customSnapshot.contentRating
        _selectedAchievementTitleKey.value = customSnapshot.selectedAchievementTitleKey
        if (customSnapshot.selectedAchievementTitleKey.isBlank() && activeUserId != null &&
            confirmedOptions.containsKey(ThbCustomOptionCatalog.ACHIEV_TITLE.remoteKey)
        ) {
            _resolvedAchievementTitleDisplay.value = ""
        }
        _editorDefaults.value = EditorDefaultsSnapshot.fromRawOptions(effective)
        _feedDefaults.value = FeedDefaultsSnapshot.fromRawOptions(effective)
        _readingDisplayDefaults.value = ReadingDisplayDefaultsSnapshot.fromRawOptions(
            rawOptions = effective,
            customPrefs = customSnapshot
        )
    }
}
