package cc.thbwiki.reader.ui.viewmodel

import androidx.compose.runtime.Immutable
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import cc.thbwiki.reader.data.auth.AuthRepository
import cc.thbwiki.reader.data.auth.AuthSessionState
import cc.thbwiki.reader.data.local.FavoriteEntity
import cc.thbwiki.reader.data.local.HistoryEntity
import cc.thbwiki.reader.data.local.OfflineArticleMetadata
import cc.thbwiki.reader.data.repository.LibraryGateway
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

@Immutable
data class LibraryUiState(
    val selectedTab: Int = 0,
    val isLoggedIn: Boolean = false,
    val unreadNotificationsCount: Int = 0,
    val favorites: List<FavoriteEntity> = emptyList(),
    val history: List<HistoryEntity> = emptyList(),
    val offlineArticles: List<OfflineArticleMetadata> = emptyList(),
    val offlineTotalBytes: Long = 0L,
    val selectedOfflineTitles: Set<String> = emptySet(),
    val isBatchCaching: Boolean = false,
    val batchProgressText: String? = null,
    val showClearOfflineDialog: Boolean = false,
    val showWatchlistLoginSheet: Boolean = false
)

sealed interface LibraryUiEffect {
    data class ShowToast(val message: String) : LibraryUiEffect
    data object NavigateToWatchlist : LibraryUiEffect
}

private data class LibraryLocalUiFlags(
    val selectedTab: Int = 0,
    val selectedOfflineTitles: Set<String> = emptySet(),
    val isBatchCaching: Boolean = false,
    val batchProgressText: String? = null,
    val showClearOfflineDialog: Boolean = false,
    val showWatchlistLoginSheet: Boolean = false
)

class LibraryViewModel(
    private val gateway: LibraryGateway,
    private val savedStateHandle: SavedStateHandle
) : ViewModel() {

    val authRepository: AuthRepository
        get() = gateway.authRepository

    private val localFlags = MutableStateFlow(
        LibraryLocalUiFlags(
            selectedTab = (savedStateHandle.get<Int>(KEY_SELECTED_TAB) ?: 0).coerceIn(0, 2)
        )
    )

    val uiState: StateFlow<LibraryUiState> = combine(
        gateway.authSessionState,
        gateway.unreadNotificationsCount,
        gateway.observeFavorites(),
        gateway.observeHistory(),
        gateway.observeOfflineArticles(),
        gateway.observeOfflineTotalBytes(),
        localFlags
    ) { values ->
        val auth = values[0] as AuthSessionState
        val unread = values[1] as Int
        @Suppress("UNCHECKED_CAST")
        val favorites = values[2] as List<FavoriteEntity>
        @Suppress("UNCHECKED_CAST")
        val history = values[3] as List<HistoryEntity>
        @Suppress("UNCHECKED_CAST")
        val offlineArticles = values[4] as List<OfflineArticleMetadata>
        val offlineTotalBytes = values[5] as Long
        val flags = values[6] as LibraryLocalUiFlags

        val validSelection = flags.selectedOfflineTitles.intersect(
            offlineArticles.mapTo(HashSet()) { it.normalizedTitle }
        )

        LibraryUiState(
            selectedTab = flags.selectedTab,
            isLoggedIn = auth is AuthSessionState.LoggedIn,
            unreadNotificationsCount = unread,
            favorites = favorites,
            history = history,
            offlineArticles = offlineArticles,
            offlineTotalBytes = offlineTotalBytes,
            selectedOfflineTitles = validSelection,
            isBatchCaching = flags.isBatchCaching,
            batchProgressText = flags.batchProgressText,
            showClearOfflineDialog = flags.showClearOfflineDialog,
            showWatchlistLoginSheet = flags.showWatchlistLoginSheet
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = LibraryUiState(
            selectedTab = (savedStateHandle.get<Int>(KEY_SELECTED_TAB) ?: 0).coerceIn(0, 2),
            isLoggedIn = gateway.authSessionState.value is AuthSessionState.LoggedIn,
            unreadNotificationsCount = gateway.unreadNotificationsCount.value
        )
    )

    private val _effects = ThbEventChannel<LibraryUiEffect>()
    val effects = _effects.events

    private var batchSyncJob: Job? = null

    fun selectTab(tab: Int) {
        val clamped = tab.coerceIn(0, 2)
        savedStateHandle[KEY_SELECTED_TAB] = clamped
        localFlags.update { it.copy(selectedTab = clamped) }
    }

    fun clearHistory() {
        viewModelScope.launch {
            gateway.clearHistory()
        }
    }

    fun deleteOfflineArticle(title: String) {
        viewModelScope.launch {
            gateway.deleteOfflineArticle(title)
            localFlags.update { it.copy(selectedOfflineTitles = it.selectedOfflineTitles - title) }
        }
    }

    fun toggleOfflineSelection(title: String) {
        localFlags.update { cur ->
            val next = if (title in cur.selectedOfflineTitles) {
                cur.selectedOfflineTitles - title
            } else {
                cur.selectedOfflineTitles + title
            }
            cur.copy(selectedOfflineTitles = next)
        }
    }

    fun clearOfflineSelection() {
        localFlags.update { it.copy(selectedOfflineTitles = emptySet()) }
    }

    fun deleteSelectedOfflineArticles() {
        val targets = localFlags.value.selectedOfflineTitles.toList()
        if (targets.isEmpty()) return
        viewModelScope.launch {
            gateway.deleteOfflineArticles(targets)
            localFlags.update { it.copy(selectedOfflineTitles = emptySet()) }
            _effects.trySend(LibraryUiEffect.ShowToast("已删除 ${targets.size} 篇离线快照"))
        }
    }

    fun syncFavoritesIncremental() {
        val state = uiState.value
        if (localFlags.value.isBatchCaching || state.favorites.isEmpty()) return
        val titles = state.favorites.map { it.title }
        batchSyncJob?.cancel()
        batchSyncJob = viewModelScope.launch {
            localFlags.update {
                it.copy(
                    isBatchCaching = true,
                    batchProgressText = "正在校验 ${titles.size} 篇收藏修订版本…"
                )
            }
            try {
                val summary = gateway.syncFavoritesOfflineIncremental(titles) { done, total ->
                    localFlags.update { it.copy(batchProgressText = "正在同步 $done/$total…") }
                }
                val msg = buildString {
                    if (summary.savedNewCount > 0) append("新增 ${summary.savedNewCount} 篇")
                    if (summary.updatedCount > 0) {
                        if (isNotEmpty()) append("，")
                        append("更新 ${summary.updatedCount} 篇")
                    }
                    if (isEmpty()) append("已全部为最新离线快照")
                    if (summary.skippedUpToDateCount > 0 && summary.savedCount > 0) {
                        append("，跳过最新 ${summary.skippedUpToDateCount} 篇")
                    }
                    if (summary.failedCount > 0) append("，失败 ${summary.failedCount} 篇")
                }
                _effects.trySend(LibraryUiEffect.ShowToast(msg))
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                _effects.trySend(LibraryUiEffect.ShowToast("离线同步失败：${t.message ?: "网络异常"}"))
            } finally {
                localFlags.update { it.copy(isBatchCaching = false, batchProgressText = null) }
            }
        }
    }

    fun syncOutdatedOfflineArticles() {
        if (localFlags.value.isBatchCaching) return
        batchSyncJob?.cancel()
        batchSyncJob = viewModelScope.launch {
            localFlags.update {
                it.copy(
                    isBatchCaching = true,
                    batchProgressText = "正在检查离线快照修订更新…"
                )
            }
            try {
                val summary = gateway.syncOutdatedOfflineArticles { done, total ->
                    localFlags.update { it.copy(batchProgressText = "正在检查/更新 $done/$total…") }
                }
                val msg = buildString {
                    if (summary.updatedCount > 0) {
                        append("已增量更新 ${summary.updatedCount} 篇离线快照")
                    } else {
                        append("所有离线快照均为最新版本")
                    }
                    if (summary.failedCount > 0) append("，失败 ${summary.failedCount} 篇")
                }
                _effects.trySend(LibraryUiEffect.ShowToast(msg))
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                _effects.trySend(LibraryUiEffect.ShowToast("检查更新失败：${t.message ?: "网络异常"}"))
            } finally {
                localFlags.update { it.copy(isBatchCaching = false, batchProgressText = null) }
            }
        }
    }

    fun requestClearAllOffline() {
        localFlags.update { it.copy(showClearOfflineDialog = true) }
    }

    fun dismissClearAllOffline() {
        localFlags.update { it.copy(showClearOfflineDialog = false) }
    }

    fun confirmClearAllOffline() {
        localFlags.update { it.copy(showClearOfflineDialog = false, selectedOfflineTitles = emptySet()) }
        viewModelScope.launch {
            gateway.clearAllOfflineArticles()
            _effects.trySend(LibraryUiEffect.ShowToast("已清理全部离线缓存"))
        }
    }

    fun onWatchlistBannerClick() {
        if (uiState.value.isLoggedIn) {
            _effects.trySend(LibraryUiEffect.NavigateToWatchlist)
        } else {
            localFlags.update { it.copy(showWatchlistLoginSheet = true) }
        }
    }

    fun dismissWatchlistLoginSheet() {
        localFlags.update { it.copy(showWatchlistLoginSheet = false) }
    }

    fun onLoginSuccess(username: String) {
        localFlags.update { it.copy(showWatchlistLoginSheet = false) }
        _effects.trySend(LibraryUiEffect.ShowToast("已登录为 $username"))
        _effects.trySend(LibraryUiEffect.NavigateToWatchlist)
    }

    companion object {
        private const val KEY_SELECTED_TAB = "library_selected_tab"
    }
}
