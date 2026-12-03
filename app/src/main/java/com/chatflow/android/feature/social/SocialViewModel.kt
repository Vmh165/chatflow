package com.chatflow.android.feature.social

import android.util.Log
import com.chatflow.android.common.tryOrElsePropagatingCancellation
import com.chatflow.android.feature.common.toUserFacingMessage

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import com.chatflow.android.domain.auth.ChatUser
import com.chatflow.android.domain.social.Friend
import com.chatflow.android.domain.social.FriendRequest
import com.chatflow.android.domain.social.PublicProfile
import com.chatflow.android.domain.social.SocialRepository
import com.chatflow.android.domain.social.normalizeUsername
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch

data class SocialUiState(
    val username: String = "",
    val searchText: String = "",
    val searchLoading: Boolean = false,
    val searchResult: PublicProfile? = null,
    val searchMessage: String? = null,
    val ownProfile: PublicProfile? = null,
    val incoming: List<FriendRequest> = emptyList(),
    val incomingLoading: Boolean = true,
    val incomingError: String? = null,
    val incomingRetrying: Boolean = false,
    val outgoing: List<FriendRequest> = emptyList(),
    val outgoingLoading: Boolean = true,
    val outgoingError: String? = null,
    val outgoingRetrying: Boolean = false,
    val requestProfiles: Map<String, PublicProfile> = emptyMap(),
    val friends: List<Pair<Friend, PublicProfile?>> = emptyList(),
    val friendsLoading: Boolean = true,
    val friendsError: String? = null,
    val friendsRetrying: Boolean = false,
    val busy: Boolean = false,
    val error: String? = null,
    val info: String? = null,
)

enum class SocialActionDestination { SEARCH, FRIENDS }

data class SocialActionNotice(
    val id: Long,
    val destination: SocialActionDestination,
    val message: String,
    val isError: Boolean,
)

class SocialViewModel(
    private val user: ChatUser,
    private val repository: SocialRepository,
    private val parentScopeOverride: CoroutineScope? = null,
    private val searchDebounceMillis: Long = SEARCH_DEBOUNCE_MILLIS,
) : ViewModel() {
    private enum class Listener { INCOMING, OUTGOING, FRIENDS }

    private val listenerJobs = mutableMapOf<Listener, Job>()
    private val listenerGenerations = mutableMapOf<Listener, Long>()
    private var nextListenerGeneration = 0L
    private var accountJob: Job? = null
    private var accountScope: CoroutineScope? = null
    private var activeActionCount = 0
    private var searchJob: Job? = null
    private var searchDebounceJob: Job? = null
    private var searchGeneration = 0L
    private val _state = MutableStateFlow(SocialUiState())
    val state = _state.asStateFlow()
    private val _actionNotices = MutableSharedFlow<SocialActionNotice>(extraBufferCapacity = 8)
    val actionNotices = _actionNotices.asSharedFlow()
    private var nextNoticeId = 0L
    private var latestNotice: SocialActionNotice? = null

    fun startListening() {
        if (accountJob?.isActive == true) return

        invalidateSearch()
        _state.value = SocialUiState()
        val parentScope = parentScopeOverride ?: viewModelScope
        val job = SupervisorJob(parentScope.coroutineContext[Job])
        accountJob = job
        val scope = CoroutineScope(parentScope.coroutineContext + job)
        accountScope = scope

        scope.launch {
            try {
                val profile = repository.getPublicProfile(user.uid)
                _state.value = _state.value.copy(ownProfile = profile, username = profile?.username.orEmpty())
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                _state.value = _state.value.copy(error = error.toUserFacingMessage("Không tải được hồ sơ công khai."))
            }
        }
        startIncomingListener(scope)
        startOutgoingListener(scope)
        startFriendsListener(scope)
    }

    fun retryIncomingListener() = retryListener(Listener.INCOMING)
    fun retryOutgoingListener() = retryListener(Listener.OUTGOING)
    fun retryFriendsListener() = retryListener(Listener.FRIENDS)

    private fun retryListener(listener: Listener) {
        val scope = activeAccountScope() ?: return
        val state = _state.value
        val hasError = when (listener) {
            Listener.INCOMING -> state.incomingError != null
            Listener.OUTGOING -> state.outgoingError != null
            Listener.FRIENDS -> state.friendsError != null
        }
        if (listenerJobs[listener]?.isActive == true && !hasError) return
        when (listener) {
            Listener.INCOMING -> _state.value = state.copy(incomingLoading = true, incomingError = null, incomingRetrying = true)
            Listener.OUTGOING -> _state.value = state.copy(
                outgoingLoading = true,
                outgoingError = null,
                outgoingRetrying = true,
                error = if (state.error == state.outgoingError) null else state.error,
            )
            Listener.FRIENDS -> _state.value = state.copy(
                friendsLoading = true,
                friendsError = null,
                friendsRetrying = true,
                error = if (state.error == state.friendsError) null else state.error,
            )
        }
        when (listener) {
            Listener.INCOMING -> startIncomingListener(scope)
            Listener.OUTGOING -> startOutgoingListener(scope)
            Listener.FRIENDS -> startFriendsListener(scope)
        }
    }

    private fun nextGeneration(listener: Listener): Long {
        val generation = ++nextListenerGeneration
        listenerGenerations[listener] = generation
        listenerJobs.remove(listener)?.cancel()
        return generation
    }

    private fun isCurrent(listener: Listener, generation: Long): Boolean =
        accountJob?.isActive == true && listenerGenerations[listener] == generation

    private fun startIncomingListener(scope: CoroutineScope) {
        val generation = nextGeneration(Listener.INCOMING)
        listenerJobs[Listener.INCOMING] = scope.launch {
            repository.observeRequests(user.uid, outgoing = false)
                .catch { error ->
                    if (isCurrent(Listener.INCOMING, generation)) {
                        Log.e("ChatFlow", "incoming_request_query_failed", error)
                        _state.value = _state.value.copy(
                            incomingLoading = false,
                            incomingError = error.toUserFacingMessage("Không thể tải lời mời đã nhận."),
                            incomingRetrying = false,
                        )
                    }
                }
                .collect { requests ->
                    if (!isCurrent(Listener.INCOMING, generation)) return@collect
                    _state.value = _state.value.copy(
                        incoming = requests,
                        incomingLoading = false,
                        incomingError = null,
                        incomingRetrying = false,
                    )
                    try {
                        val profiles = loadProfiles(requests.map { it.senderId })
                        if (isCurrent(Listener.INCOMING, generation)) {
                            _state.value = _state.value.copy(requestProfiles = _state.value.requestProfiles + profiles)
                        }
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (error: Exception) {
                        if (isCurrent(Listener.INCOMING, generation)) {
                            _state.value = _state.value.copy(
                                incomingError = error.toUserFacingMessage("Không thể tải hồ sơ người gửi lời mời."),
                            )
                        }
                    }
                }
        }
    }

    private fun startOutgoingListener(scope: CoroutineScope) {
        val generation = nextGeneration(Listener.OUTGOING)
        listenerJobs[Listener.OUTGOING] = scope.launch {
            repository.observeRequests(user.uid, outgoing = true)
                .catch { error ->
                    if (isCurrent(Listener.OUTGOING, generation)) {
                        Log.e("ChatFlow", "outgoing_request_query_failed", error)
                        val message = error.toUserFacingMessage("Không thể tải lời mời đã gửi.")
                        _state.value = _state.value.copy(
                            outgoingLoading = false,
                            outgoingError = message,
                            outgoingRetrying = false,
                            error = message,
                        )
                    }
                }
                .collect { requests ->
                    if (!isCurrent(Listener.OUTGOING, generation)) return@collect
                    val previousError = _state.value.outgoingError
                    _state.value = _state.value.copy(
                        outgoing = requests,
                        outgoingLoading = false,
                        outgoingError = null,
                        outgoingRetrying = false,
                        error = if (_state.value.error == previousError) null else _state.value.error,
                    )
                    try {
                        val profiles = loadProfiles(requests.map { it.recipientId })
                        if (isCurrent(Listener.OUTGOING, generation)) {
                            _state.value = _state.value.copy(requestProfiles = _state.value.requestProfiles + profiles)
                        }
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (error: Exception) {
                        if (isCurrent(Listener.OUTGOING, generation)) {
                            val message = error.toUserFacingMessage("Không thể tải hồ sơ người nhận lời mời.")
                            _state.value = _state.value.copy(outgoingError = message, error = message)
                        }
                    }
                }
        }
    }

    private fun startFriendsListener(scope: CoroutineScope) {
        val generation = nextGeneration(Listener.FRIENDS)
        listenerJobs[Listener.FRIENDS] = scope.launch {
            repository.observeFriends(user.uid)
                .catch { error ->
                    if (isCurrent(Listener.FRIENDS, generation)) {
                        val message = error.toUserFacingMessage("Không thể tải danh sách bạn bè.")
                        _state.value = _state.value.copy(
                            friendsLoading = false,
                            friendsError = message,
                            friendsRetrying = false,
                            error = message,
                        )
                    }
                }
                .collect { friends ->
                    if (!isCurrent(Listener.FRIENDS, generation)) return@collect
                    val previousError = _state.value.friendsError
                    _state.value = _state.value.copy(
                        friendsLoading = false,
                        friendsError = null,
                        friendsRetrying = false,
                        error = if (_state.value.error == previousError) null else _state.value.error,
                    )
                    try {
                        val profiles = friends.associateWith { friend -> getPublicProfileOrNull(friend.uid) }
                        if (isCurrent(Listener.FRIENDS, generation)) {
                            _state.value = _state.value.copy(
                                friends = profiles.entries.map { it.key to it.value },
                                friendsLoading = false,
                                friendsError = null,
                            )
                        }
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (error: Exception) {
                        if (isCurrent(Listener.FRIENDS, generation)) {
                            val message = error.toUserFacingMessage("Không thể tải hồ sơ bạn bè.")
                        _state.value = _state.value.copy(friendsError = message, friendsRetrying = false, error = message)
                        }
                    }
                }
        }
    }
    fun changeUsername(value: String) { _state.value = _state.value.copy(username = value, error = null) }

    fun saveUsername(displayName: String) = action {
        val profile = repository.claimUsername(user.uid, _state.value.username, displayName.ifBlank { user.displayName })
        _state.value = _state.value.copy(ownProfile = profile, username = profile.username, info = "Tên người dùng đã được tạo.")
    }

    fun changeSearch(value: String) {
        if (value == _state.value.searchText) return
        invalidateSearch()
        val state = _state.value
        _state.value = state.copy(
            searchText = value,
            searchLoading = false,
            searchResult = null,
            searchMessage = null,
            error = null,
            busy = activeActionCount > 0,
        )
        if (value.isNotBlank()) {
            val scope = activeAccountScope() ?: return
            searchDebounceJob = scope.launch {
                delay(searchDebounceMillis)
                if (_state.value.searchText == value) {
                    searchDebounceJob = null
                    search()
                }
            }
        }
    }

    fun search() {
        val scope = activeAccountScope() ?: return
        searchDebounceJob?.cancel()
        searchDebounceJob = null
        invalidateSearch()
        val generation = searchGeneration
        val query = _state.value.searchText
        _state.value = _state.value.copy(
            searchLoading = true,
            searchResult = null,
            searchMessage = null,
            error = null,
            info = null,
            busy = true,
        )
        searchJob = scope.launch {
            try {
                val ownUsername = _state.value.ownProfile?.username?.let(::normalizeSearchUsername)
                if (!ownUsername.isNullOrBlank() && normalizeSearchUsername(query) == ownUsername) {
                    if (isCurrentSearch(generation)) {
                        _state.value = _state.value.copy(
                            searchResult = null,
                            searchMessage = "Bạn không thể tìm hoặc kết bạn với chính mình.",
                            error = null,
                        )
                    }
                    return@launch
                }
                val result = repository.findByUsername(query)
                if (isCurrentSearch(generation)) {
                    val found = result?.takeIf { it.uid != user.uid }
                    _state.value = _state.value.copy(
                        searchResult = found,
                        searchMessage = when {
                            result?.uid == user.uid -> "Bạn không thể tìm hoặc kết bạn với chính mình."
                            found == null -> "Không tìm thấy tên người dùng này."
                            else -> null
                        },
                        error = null,
                    )
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                if (isCurrentSearch(generation)) {
                    _state.value = _state.value.copy(
                        searchResult = null,
                        error = error.toUserFacingMessage("Không thể tìm người dùng. Vui lòng thử lại."),
                    )
                }
            } finally {
                if (isCurrentSearch(generation)) {
                    _state.value = _state.value.copy(
                        searchLoading = false,
                        busy = activeActionCount > 0,
                    )
                }
            }
        }
    }

    private fun invalidateSearch() {
        searchGeneration++
        searchJob?.cancel()
        searchJob = null
        searchDebounceJob?.cancel()
        searchDebounceJob = null
    }

    private fun isCurrentSearch(generation: Long): Boolean =
        generation == searchGeneration && accountJob?.isActive == true

    private fun normalizeSearchUsername(value: String): String = normalizeUsername(value)
    fun sendRequest(profile: PublicProfile) = action(
        noticeDestination = SocialActionDestination.SEARCH,
        successNotice = "Đã gửi lời mời kết bạn.",
    ) {
        require(profile.uid != user.uid) { "Bạn không thể kết bạn với chính mình." }
        repository.sendRequest(user.uid, profile.uid)
    }

    fun respond(request: FriendRequest, accept: Boolean) = action(
        acceptAction = accept,
        noticeDestination = SocialActionDestination.FRIENDS,
        successNotice = if (accept) "Đã chấp nhận lời mời." else "Đã từ chối lời mời.",
    ) {
        if (accept) Log.i("ChatFlow", "accept_viewmodel_started")
        repository.respondToRequest(request, accept)
        if (accept) Log.i("ChatFlow", "accept_ui_state_published")
    }

    fun consumeActionNotice(id: Long) {
        val notice = latestNotice?.takeIf { it.id == id } ?: return
        latestNotice = null
        _state.value = when {
            notice.isError && _state.value.error == notice.message -> _state.value.copy(error = null)
            !notice.isError && _state.value.info == notice.message -> _state.value.copy(info = null)
            else -> _state.value
        }
    }

    private fun action(
        acceptAction: Boolean = false,
        noticeDestination: SocialActionDestination? = null,
        successNotice: String? = null,
        block: suspend () -> Unit,
    ) {
        val scope = activeAccountScope() ?: return
        scope.launch {
            activeActionCount++
            _state.value = _state.value.copy(busy = true, error = null, info = null)
            try {
                block()
                successNotice?.let { message ->
                    _state.value = _state.value.copy(info = message)
                    publishActionNotice(noticeDestination!!, message, isError = false)
                }
            }
            catch (cancelled: CancellationException) { throw cancelled }
            catch (error: Exception) {
                if (acceptAction) Log.w("ChatFlow", "accept_ui_action_failed")
                val message = error.toUserFacingMessage("Thao tác thất bại. Kiểm tra Firestore Rules và thử lại.")
                _state.value = _state.value.copy(error = message)
                noticeDestination?.let { publishActionNotice(it, message, isError = true) }
            }
            finally {
                activeActionCount--
                _state.value = _state.value.copy(busy = activeActionCount > 0 || _state.value.searchLoading)
            }
        }
    }

    private fun publishActionNotice(destination: SocialActionDestination, message: String, isError: Boolean) {
        val notice = SocialActionNotice(++nextNoticeId, destination, message, isError)
        latestNotice = notice
        _actionNotices.tryEmit(notice)
    }

    private suspend fun loadProfiles(uids: List<String>): Map<String, PublicProfile> = buildMap {
        uids.distinct().forEach { uid -> repository.getPublicProfile(uid)?.let { put(uid, it) } }
    }

    private suspend fun getPublicProfileOrNull(uid: String): PublicProfile? =
        tryOrElsePropagatingCancellation({ repository.getPublicProfile(uid) }) { null }

    fun stopListening() {
        invalidateSearch()
        accountJob?.cancel()
        accountJob = null
        accountScope = null
        listenerJobs.values.forEach { it.cancel() }
        listenerJobs.clear()
        listenerGenerations.clear()
        latestNotice = null
        _state.value = SocialUiState()
    }

    private fun activeAccountScope(): CoroutineScope? =
        accountScope?.takeIf { accountJob?.isActive == true }

    override fun onCleared() {
        stopListening()
        super.onCleared()
    }

    companion object {
        private const val SEARCH_DEBOUNCE_MILLIS = 350L

        fun factory(user: ChatUser, repository: SocialRepository) = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T = SocialViewModel(user, repository) as T
        }
    }
}
