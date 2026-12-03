package com.chatflow.android.feature.notifications

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.chatflow.android.data.backend.BackendNotification
import com.chatflow.android.data.backend.BackendNotificationRepository
import com.chatflow.android.data.backend.NotificationLiveEvent
import com.chatflow.android.feature.backend.toBackendUserMessage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class NotificationUiState(
    val notifications: List<BackendNotification> = emptyList(),
    val unreadCount: Int = 0,
    val loading: Boolean = false,
    val loadingMore: Boolean = false,
    val error: String? = null,
    val nextCursor: String? = null,
    val hasMore: Boolean = false,
)

class BackendNotificationViewModel(
    private val repository: BackendNotificationRepository,
    private val parentScopeOverride: CoroutineScope? = null,
) : ViewModel() {
    private var job: Job? = null
    private var scope: CoroutineScope? = null
    private var liveJob: Job? = null

    private val _state = MutableStateFlow(NotificationUiState())
    val state = _state.asStateFlow()

    fun start() {
        if (job?.isActive == true) return
        val parent = parentScopeOverride ?: viewModelScope
        val supervisor = SupervisorJob(parent.coroutineContext[Job])
        job = supervisor
        val activeScope = CoroutineScope(parent.coroutineContext + supervisor)
        scope = activeScope

        startObservingSocket(activeScope)
        refresh()
    }

    private fun startObservingSocket(activeScope: CoroutineScope) {
        liveJob?.cancel()
        liveJob = activeScope.launch {
            try {
                repository.observeLiveEvents().collect { event ->
                    when (event) {
                        is NotificationLiveEvent.NewNotification -> {
                            handleNewNotification(event.notification, event.serverUnreadCount)
                        }
                        is NotificationLiveEvent.NotificationRead -> {
                            handleNotificationRead(event.notificationId, event.serverUnreadCount)
                        }
                        NotificationLiveEvent.Reconnected -> {
                            // On reconnect, re-sync with REST to avoid data loss
                            refresh(silent = true)
                        }
                    }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                // Socket error: silent fallback to periodic/manual refresh
            }
        }
    }

    fun refresh(silent: Boolean = false) {
        val activeScope = scope?.takeIf { job?.isActive == true } ?: return
        activeScope.launch {
            if (!silent) {
                _state.value = _state.value.copy(loading = true, error = null)
            }
            try {
                val page = repository.getNotifications(limit = 20)
                _state.value = _state.value.copy(
                    notifications = page.notifications,
                    unreadCount = maxOf(0, page.unreadCount),
                    nextCursor = page.nextCursor,
                    hasMore = page.nextCursor != null,
                    loading = false,
                    error = null,
                )
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                _state.value = _state.value.copy(
                    loading = false,
                    error = failure.toBackendUserMessage("Không thể tải thông báo. Hãy thử lại."),
                )
            }
        }
    }

    fun loadMore() {
        val activeScope = scope?.takeIf { job?.isActive == true } ?: return
        val current = _state.value
        val cursor = current.nextCursor
        if (current.loadingMore || current.loading || cursor.isNullOrBlank()) return

        activeScope.launch {
            _state.value = _state.value.copy(loadingMore = true)
            try {
                val page = repository.getNotifications(limit = 20, before = cursor)
                val existingIds = _state.value.notifications.map { it.id }.toSet()
                val newOnes = page.notifications.filterNot { existingIds.contains(it.id) }

                _state.value = _state.value.copy(
                    notifications = _state.value.notifications + newOnes,
                    unreadCount = maxOf(0, page.unreadCount),
                    nextCursor = page.nextCursor,
                    hasMore = page.nextCursor != null,
                    loadingMore = false,
                )
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                _state.value = _state.value.copy(loadingMore = false)
            }
        }
    }

    fun markAsRead(notificationId: String) {
        val activeScope = scope?.takeIf { job?.isActive == true } ?: return
        val current = _state.value
        val target = current.notifications.find { it.id == notificationId }
        if (target == null || target.isRead) return

        // Optimistically mark as read and decrement unread count (preventing negative count)
        val updatedList = current.notifications.map {
            if (it.id == notificationId) it.copy(isRead = true) else it
        }
        val localUnread = maxOf(0, current.unreadCount - 1)
        _state.value = current.copy(notifications = updatedList, unreadCount = localUnread)

        activeScope.launch {
            try {
                val serverUnread = repository.markAsRead(notificationId)
                if (serverUnread != null) {
                    _state.value = _state.value.copy(unreadCount = maxOf(0, serverUnread))
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                // If failed, state remains or will be re-synced on next refresh
            }
        }
    }

    private fun handleNewNotification(newNotif: BackendNotification, serverUnreadCount: Int?) {
        val current = _state.value
        val exists = current.notifications.any { it.id == newNotif.id }
        if (exists) {
            // Already present, do not duplicate or double-count unread
            val updated = current.notifications.map { if (it.id == newNotif.id) newNotif else it }
            val newUnread = serverUnreadCount?.let { maxOf(0, it) } ?: current.unreadCount
            _state.value = current.copy(notifications = updated, unreadCount = newUnread)
            return
        }

        val updatedList = listOf(newNotif) + current.notifications
        val newUnread = if (serverUnreadCount != null) {
            maxOf(0, serverUnreadCount)
        } else if (!newNotif.isRead) {
            current.unreadCount + 1
        } else {
            current.unreadCount
        }
        _state.value = current.copy(notifications = updatedList, unreadCount = maxOf(0, newUnread))
    }

    private fun handleNotificationRead(notificationId: String, serverUnreadCount: Int?) {
        val current = _state.value
        val target = current.notifications.find { it.id == notificationId }
        val wasUnread = target != null && !target.isRead

        val updatedList = current.notifications.map {
            if (it.id == notificationId) it.copy(isRead = true) else it
        }
        val newUnread = if (serverUnreadCount != null) {
            maxOf(0, serverUnreadCount)
        } else if (wasUnread) {
            maxOf(0, current.unreadCount - 1)
        } else {
            current.unreadCount
        }
        _state.value = current.copy(notifications = updatedList, unreadCount = maxOf(0, newUnread))
    }

    fun stop() {
        liveJob?.cancel()
        liveJob = null
        job?.cancel()
        job = null
        scope = null
        _state.value = NotificationUiState()
    }

    override fun onCleared() {
        stop()
        super.onCleared()
    }

    companion object {
        fun factory(repository: BackendNotificationRepository) = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T =
                BackendNotificationViewModel(repository) as T
        }
    }
}
