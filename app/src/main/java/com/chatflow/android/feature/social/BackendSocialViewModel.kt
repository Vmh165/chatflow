package com.chatflow.android.feature.social

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.chatflow.android.data.backend.BackendActionResult
import com.chatflow.android.data.backend.BackendFriend
import com.chatflow.android.data.backend.BackendFriendRequest
import com.chatflow.android.data.backend.BackendSearchUser
import com.chatflow.android.data.backend.BackendSocialRepository
import com.chatflow.android.feature.backend.toBackendUserMessage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class BackendSocialUiState(
    val query: String = "",
    val searchLoading: Boolean = false,
    val searchResults: List<BackendSearchUser> = emptyList(),
    val searchError: String? = null,
    val incoming: List<BackendFriendRequest> = emptyList(),
    val outgoing: List<BackendFriendRequest> = emptyList(),
    val friends: List<BackendFriend> = emptyList(),
    val loading: Boolean = true,
    val refreshing: Boolean = false,
    val busyIds: Set<String> = emptySet(),
    val error: String? = null,
    val info: String? = null,
)

class BackendSocialViewModel(
    private val repository: BackendSocialRepository,
    private val parentScopeOverride: CoroutineScope? = null,
    private val searchDebounceMillis: Long = 350,
) : ViewModel() {
    private var accountJob: Job? = null
    private var scope: CoroutineScope? = null
    private var searchJob: Job? = null
    private var searchGeneration = 0L
    private val _state = MutableStateFlow(BackendSocialUiState())
    val state = _state.asStateFlow()

    fun start() {
        if (accountJob?.isActive == true) return
        val parent = parentScopeOverride ?: viewModelScope
        val job = SupervisorJob(parent.coroutineContext[Job])
        accountJob = job
        scope = CoroutineScope(parent.coroutineContext + job)
        refresh()
    }

    fun refresh() {
        val active = scope?.takeIf { accountJob?.isActive == true } ?: return
        active.launch {
            val wasLoaded = !_state.value.loading
            _state.value = _state.value.copy(
                loading = !wasLoaded,
                refreshing = wasLoaded,
                error = null,
                info = null,
            )
            try {
                val incoming = repository.getIncomingRequests()
                val outgoing = repository.getOutgoingRequests()
                val friends = repository.getFriends()
                _state.value = _state.value.copy(
                    incoming = incoming,
                    outgoing = outgoing,
                    friends = friends,
                    loading = false,
                    refreshing = false,
                    error = null,
                )
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                _state.value = _state.value.copy(
                    loading = false,
                    refreshing = false,
                    error = failure.toBackendUserMessage("Unable to load social data. Please try again."),
                )
            }
        }
    }

    fun changeQuery(query: String) {
        _state.value = _state.value.copy(query = query, searchError = null)
        val active = scope?.takeIf { accountJob?.isActive == true } ?: return
        searchJob?.cancel()
        val generation = ++searchGeneration
        if (query.isBlank()) {
            _state.value = _state.value.copy(searchLoading = false, searchResults = emptyList(), searchError = null)
            return
        }
        searchJob = active.launch {
            _state.value = _state.value.copy(searchLoading = true, searchResults = emptyList())
            delay(searchDebounceMillis)
            try {
                val results = repository.searchUsers(query.trim()).users
                if (generation == searchGeneration) {
                    _state.value = _state.value.copy(searchResults = results, searchLoading = false, searchError = null)
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                if (generation == searchGeneration) {
                    _state.value = _state.value.copy(
                        searchLoading = false,
                        searchResults = emptyList(),
                        searchError = failure.toBackendUserMessage("Search failed. Please try again."),
                    )
                }
            }
        }
    }

    fun sendRequest(userId: String) = perform(userId, "Friend request sent.") { repository.sendFriendRequest(userId) }
    fun accept(requestId: String) = perform(requestId, "Friend request accepted.") { repository.acceptRequest(requestId) }
    fun reject(requestId: String) = perform(requestId, "Friend request rejected.") { repository.rejectRequest(requestId) }
    fun cancel(requestId: String) = perform(requestId, "Friend request cancelled.") { repository.cancelRequest(requestId) }
    fun removeFriend(friendId: String) = perform(friendId, "Friend removed.") { repository.removeFriend(friendId) }

    private fun perform(id: String, success: String, action: suspend () -> Any) {
        val active = scope?.takeIf { accountJob?.isActive == true } ?: return
        active.launch {
            _state.value = _state.value.copy(busyIds = _state.value.busyIds + id, error = null, info = null)
            try {
                action()
                loadAfterAction(success)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                _state.value = _state.value.copy(error = failure.toBackendUserMessage("Action failed. Please try again."))
            } finally {
                _state.value = _state.value.copy(busyIds = _state.value.busyIds - id)
            }
        }
    }

    private suspend fun loadAfterAction(success: String) {
        try {
            val incoming = repository.getIncomingRequests()
            val outgoing = repository.getOutgoingRequests()
            val friends = repository.getFriends()
            _state.value = _state.value.copy(
                incoming = incoming,
                outgoing = outgoing,
                friends = friends,
                info = success,
                error = null,
            )
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            _state.value = _state.value.copy(
                error = "Action succeeded, but refreshing the lists failed: ${failure.toBackendUserMessage("Please refresh manually.")}",
                info = null,
            )
        }
    }

    fun stop() {
        searchJob?.cancel()
        searchJob = null
        accountJob?.cancel()
        accountJob = null
        scope = null
        _state.value = BackendSocialUiState()
    }

    override fun onCleared() {
        stop()
        super.onCleared()
    }

    companion object {
        fun factory(repository: BackendSocialRepository) = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T = BackendSocialViewModel(repository) as T
        }
    }
}
