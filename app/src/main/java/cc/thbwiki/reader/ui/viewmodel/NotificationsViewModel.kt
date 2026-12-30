package cc.thbwiki.reader.ui.viewmodel

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import cc.thbwiki.reader.data.network.NetworkErrorFormatter
import cc.thbwiki.reader.data.notifications.NotificationItem
import cc.thbwiki.reader.data.notifications.NotificationReadFilter
import cc.thbwiki.reader.data.notifications.NotificationSection
import cc.thbwiki.reader.data.repository.WikiRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class NotificationsUiState(
    val activeFilter: NotificationReadFilter = NotificationReadFilter.ALL,
    val activeSection: NotificationSection = NotificationSection.ALL,
    val items: List<NotificationItem> = emptyList(),
    val nextContinue: String? = null,
    val isLoading: Boolean = false,
    val isLoadingMore: Boolean = false,
    val isMutating: Boolean = false,
    val errorMessage: String? = null
)

sealed interface NotificationsUiEffect {
    data class ShowSnackbar(val message: String) : NotificationsUiEffect
    data class ShowUndoReadSnackbar(
        val message: String,
        val targetIds: List<Long>,
        val markedRead: Boolean,
        val previousItems: List<NotificationItem>,
        val previousUnreadCount: Int
    ) : NotificationsUiEffect
}

class NotificationsViewModel(
    private val repository: WikiRepository,
    private val savedStateHandle: SavedStateHandle
) : ViewModel() {

    private val _uiState = MutableStateFlow(buildInitialState())
    val uiState: StateFlow<NotificationsUiState> = _uiState.asStateFlow()

    private val _effects = MutableSharedFlow<NotificationsUiEffect>(extraBufferCapacity = 8)
    val effects: SharedFlow<NotificationsUiEffect> = _effects.asSharedFlow()

    private var boundUserId: Int? = null
    private var loadJob: Job? = null

    private fun buildInitialState(): NotificationsUiState {
        val filterOrd = savedStateHandle.get<Int>(KEY_FILTER_ORDINAL) ?: NotificationReadFilter.ALL.ordinal
        val sectionOrd = savedStateHandle.get<Int>(KEY_SECTION_ORDINAL) ?: NotificationSection.ALL.ordinal
        return NotificationsUiState(
            activeFilter = NotificationReadFilter.entries.getOrElse(filterOrd) { NotificationReadFilter.ALL },
            activeSection = NotificationSection.entries.getOrElse(sectionOrd) { NotificationSection.ALL }
        )
    }

    fun syncUser(userId: Int?) {
        if (boundUserId == userId) return
        boundUserId = userId
        loadJob?.cancel()
        if (userId == null) {
            _uiState.update {
                it.copy(
                    items = emptyList(),
                    nextContinue = null,
                    isLoading = false,
                    isLoadingMore = false,
                    errorMessage = null
                )
            }
        } else {
            loadInitial()
        }
    }

    fun selectFilter(filter: NotificationReadFilter) {
        if (filter == _uiState.value.activeFilter) return
        savedStateHandle[KEY_FILTER_ORDINAL] = filter.ordinal
        _uiState.update { it.copy(activeFilter = filter) }
        if (boundUserId != null) loadInitial()
    }

    fun selectSection(section: NotificationSection) {
        if (section == _uiState.value.activeSection) return
        savedStateHandle[KEY_SECTION_ORDINAL] = section.ordinal
        _uiState.update { it.copy(activeSection = section) }
        if (boundUserId != null) loadInitial()
    }

    fun loadInitial() {
        if (boundUserId == null) return
        val state = _uiState.value
        loadJob?.cancel()
        loadJob = viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, errorMessage = null) }
            runCatching {
                repository.notifications.fetchNotifications(
                    filter = state.activeFilter,
                    section = state.activeSection,
                    continueToken = null
                )
            }.onSuccess { page ->
                _uiState.update {
                    it.copy(
                        items = page.items,
                        nextContinue = page.nextContinue,
                        isLoading = false
                    )
                }
                launch { repository.notifications.markSeenBestEffort() }
            }.onFailure { err ->
                if (err is CancellationException) throw err
                _uiState.update {
                    it.copy(
                        errorMessage = NetworkErrorFormatter.format(err, "通知").toCompactMessage(),
                        isLoading = false
                    )
                }
            }
        }
    }

    fun loadMore() {
        val state = _uiState.value
        val token = state.nextContinue ?: return
        if (state.isLoading || state.isLoadingMore || boundUserId == null) return
        viewModelScope.launch {
            _uiState.update { it.copy(isLoadingMore = true) }
            runCatching {
                repository.notifications.fetchNotifications(
                    filter = state.activeFilter,
                    section = state.activeSection,
                    continueToken = token
                )
            }.onSuccess { page ->
                _uiState.update { cur ->
                    val seenIds = cur.items.mapTo(HashSet()) { it.id }
                    val fresh = page.items.filter { it.id !in seenIds }
                    val nextTok = if (page.nextContinue == token || fresh.isEmpty()) null else page.nextContinue
                    cur.copy(
                        items = cur.items + fresh,
                        nextContinue = nextTok,
                        isLoadingMore = false
                    )
                }
            }.onFailure { err ->
                if (err is CancellationException) throw err
                _uiState.update { it.copy(isLoadingMore = false) }
                _effects.tryEmit(
                    NotificationsUiEffect.ShowSnackbar(
                        NetworkErrorFormatter.format(err, "加载更多通知").toCompactMessage()
                    )
                )
            }
        }
    }

    fun toggleReadState(
        targetIds: List<Long>,
        markRead: Boolean,
        snackbarLabel: String? = null,
        allowUndo: Boolean = true
    ) {
        val cleanIds = targetIds.filter { it > 0L }.distinct()
        if (cleanIds.isEmpty() || boundUserId == null) return
        val state = _uiState.value
        val previousItems = state.items
        val previousUnread = repository.notifications.unreadCount.value
        val idSet = cleanIds.toSet()

        val updated = previousItems.map { item ->
            if (item.id in idSet || item.allIds.any { it in idSet }) {
                item.copy(isRead = markRead)
            } else {
                item
            }
        }
        val filtered = when (state.activeFilter) {
            NotificationReadFilter.UNREAD -> if (markRead) updated.filterNot { it.isRead } else updated
            NotificationReadFilter.READ -> if (!markRead) updated.filter { it.isRead } else updated
            NotificationReadFilter.ALL -> updated
        }
        _uiState.update { it.copy(items = filtered, isMutating = true) }
        val optimisticDelta = if (markRead) -cleanIds.size else cleanIds.size
        repository.notifications.updateLocalUnreadCount((previousUnread + optimisticDelta).coerceAtLeast(0))

        viewModelScope.launch {
            runCatching {
                if (markRead) {
                    repository.notifications.markAsRead(cleanIds)
                } else {
                    repository.notifications.markAsUnread(cleanIds)
                }
            }.onSuccess {
                _uiState.update { it.copy(isMutating = false) }
                if (snackbarLabel != null) {
                    if (allowUndo) {
                        _effects.tryEmit(
                            NotificationsUiEffect.ShowUndoReadSnackbar(
                                message = snackbarLabel,
                                targetIds = cleanIds,
                                markedRead = markRead,
                                previousItems = previousItems,
                                previousUnreadCount = previousUnread
                            )
                        )
                    } else {
                        _effects.tryEmit(NotificationsUiEffect.ShowSnackbar(snackbarLabel))
                    }
                }
            }.onFailure { err ->
                if (err is CancellationException) throw err
                _uiState.update { it.copy(items = previousItems, isMutating = false) }
                repository.notifications.updateLocalUnreadCount(previousUnread)
                _effects.tryEmit(
                    NotificationsUiEffect.ShowSnackbar(
                        NetworkErrorFormatter.format(err, if (markRead) "标记已读" else "标记未读").toCompactMessage()
                    )
                )
            }
        }
    }

    fun undoToggleReadState(
        targetIds: List<Long>,
        wasMarkedRead: Boolean,
        previousItems: List<NotificationItem>,
        previousUnreadCount: Int
    ) {
        _uiState.update { it.copy(items = previousItems) }
        repository.notifications.updateLocalUnreadCount(previousUnreadCount)
        viewModelScope.launch {
            runCatching {
                if (wasMarkedRead) {
                    repository.notifications.markAsUnread(targetIds)
                } else {
                    repository.notifications.markAsRead(targetIds)
                }
            }.onFailure { undoErr ->
                if (undoErr is CancellationException) throw undoErr
                _effects.tryEmit(
                    NotificationsUiEffect.ShowSnackbar(
                        NetworkErrorFormatter.format(undoErr, "撤销操作").toCompactMessage()
                    )
                )
            }
        }
    }

    fun executeMarkAllRead() {
        val state = _uiState.value
        if (boundUserId == null || state.isMutating) return
        val previousItems = state.items
        val previousUnread = repository.notifications.unreadCount.value

        val nextItems = when (state.activeFilter) {
            NotificationReadFilter.UNREAD -> emptyList()
            else -> previousItems.map { it.copy(isRead = true) }
        }
        _uiState.update { it.copy(items = nextItems, isMutating = true) }
        if (state.activeSection == NotificationSection.ALL) {
            repository.notifications.updateLocalUnreadCount(0)
        }

        viewModelScope.launch {
            runCatching {
                repository.notifications.markAllAsRead(state.activeSection)
            }.onSuccess {
                _uiState.update { it.copy(isMutating = false) }
                _effects.tryEmit(NotificationsUiEffect.ShowSnackbar("已全部标记为已读"))
            }.onFailure { err ->
                if (err is CancellationException) throw err
                _uiState.update { it.copy(items = previousItems, isMutating = false) }
                repository.notifications.updateLocalUnreadCount(previousUnread)
                _effects.tryEmit(
                    NotificationsUiEffect.ShowSnackbar(
                        NetworkErrorFormatter.format(err, "全部标记已读").toCompactMessage()
                    )
                )
            }
        }
    }

    companion object {
        const val KEY_FILTER_ORDINAL = "notif_filter_ordinal"
        const val KEY_SECTION_ORDINAL = "notif_section_ordinal"
    }
}
