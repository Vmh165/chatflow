package com.chatflow.android.feature.chat

import com.chatflow.android.common.tryOrElsePropagatingCancellation
import com.chatflow.android.feature.common.toUserFacingMessage

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import com.chatflow.android.domain.auth.ChatUser
import com.chatflow.android.domain.chat.CallLog
import com.chatflow.android.domain.chat.CallLogRepository
import com.chatflow.android.domain.chat.CallLogSyncEvent
import com.chatflow.android.domain.chat.CallLogTimelineMerger
import com.chatflow.android.domain.chat.ChatMessage
import com.chatflow.android.domain.chat.Conversation
import com.chatflow.android.domain.chat.ConversationRepository
import com.chatflow.android.domain.chat.MessageType
import com.chatflow.android.data.backend.BackendConversationRepository
import com.chatflow.android.data.backend.BackendGroupRepository
import com.chatflow.android.domain.social.PublicProfile
import com.chatflow.android.domain.social.SocialRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import java.util.UUID

data class AttachedFile(
    val fileName: String,
    val mediaType: String,
    val bytes: ByteArray,
)

data class ChatUiState(
    val conversations: List<Pair<Conversation, PublicProfile?>> = emptyList(),
    val messages: List<ChatMessage> = emptyList(),
    val currentConversationId: String? = null,
    val currentConversationTitle: String? = null,
    val isCurrentConversationGroup: Boolean = false,
    val currentPeer: PublicProfile? = null,
    val text: String = "",
    val loading: Boolean = true,
    val sending: Boolean = false,
    val error: String? = null,
    val messageLoadError: String? = null,
    val pendingClientMessageId: String? = null,
    val replyingTo: ChatMessage? = null,
    val editingMessage: ChatMessage? = null,
    val attachedFile: AttachedFile? = null,
    val peerTypingName: String? = null,
    val isLoadingMore: Boolean = false,
    val canLoadMore: Boolean = true,
)

class ChatViewModel(
    private val user: ChatUser,
    private val conversationsRepository: ConversationRepository,
    private val socialRepository: SocialRepository,
    private val parentScopeOverride: CoroutineScope? = null,
    private val groupRepository: BackendGroupRepository? = null,
    private val callLogRepository: CallLogRepository? = null,
) : ViewModel() {
    private val _state = MutableStateFlow(ChatUiState())
    val state = _state.asStateFlow()
    private var accountJob: Job? = null
    private var accountScope: CoroutineScope? = null
    private var messagesJob: Job? = null
    private var callLogsJob: Job? = null
    private var typingJob: Job? = null
    private var conversationsJob: Job? = null
    private var cachedRegularMessages: List<ChatMessage> = emptyList()
    private var cachedCallLogs: List<CallLog> = emptyList()
    private var callLogNextCursor: String? = null
    private var canLoadMoreCallLogs: Boolean = false

    fun startListening() {
        if (accountJob?.isActive == true) return

        _state.value = ChatUiState(loading = true)
        val parentScope = parentScopeOverride ?: viewModelScope
        val job = SupervisorJob(parentScope.coroutineContext[Job])
        accountJob = job
        val scope = CoroutineScope(parentScope.coroutineContext + job)
        accountScope = scope
        observeConversations(scope)
    }

    fun retryConversations() {
        activeAccountScope()?.let(::observeConversations)
    }

    fun stopListening() {
        accountJob?.cancel()
        accountJob = null
        accountScope = null
        conversationsJob = null
        messagesJob = null
        callLogsJob = null
        typingJob = null
        cachedRegularMessages = emptyList()
        cachedCallLogs = emptyList()
        callLogNextCursor = null
        canLoadMoreCallLogs = false
        _state.value = ChatUiState(loading = false)
    }

    private fun activeAccountScope(): CoroutineScope? =
        accountScope?.takeIf { accountJob?.isActive == true }

    private fun observeConversations(scope: CoroutineScope) {
        conversationsJob?.cancel()
        _state.value = _state.value.copy(loading = true, error = null)
        conversationsJob = scope.launch {
            conversationsRepository.observeConversations(user.uid).catch { failure ->
                val fallback = "Không tải được danh sách hội thoại. Hãy kiểm tra kết nối rồi thử lại."
                _state.value = _state.value.copy(loading = false, error = failure.toUserFacingMessage(fallback))
            }.collect { directConversations ->
                val groups = tryOrElsePropagatingCancellation({ groupRepository?.getGroups() }) { null }.orEmpty()
                val groupConversations = groups.map { group ->
                    Conversation(
                        id = group.id,
                        memberIds = group.members.map { it.userId },
                        createdAtEpochMillis = group.createdAtEpochMillis,
                        updatedAtEpochMillis = group.createdAtEpochMillis,
                        lastMessage = group.lastMessage,
                        lastSenderId = "",
                        name = group.name,
                        isGroup = true,
                    )
                }
                val allConversations = (directConversations + groupConversations)
                    .distinctBy { it.id }
                    .sortedByDescending { it.updatedAtEpochMillis ?: it.createdAtEpochMillis ?: 0L }

                val items = allConversations.map { conversation ->
                    if (conversation.isGroup) {
                        conversation to null
                    } else {
                        val peerId = conversation.memberIds.firstOrNull { it != user.uid }
                        conversation to peerId?.let { getPublicProfileOrNull(it) }
                    }
                }
                _state.value = _state.value.copy(conversations = items, loading = false)
            }
        }
    }

    fun openWith(friend: PublicProfile) {
        val scope = activeAccountScope() ?: return
        scope.launch {
            _state.value = _state.value.copy(loading = true, error = null)
            try {
                val id = conversationsRepository.openDirectConversation(user.uid, friend.uid)
                openConversation(id, friend, friend.displayName ?: friend.username, false, scope)
            } catch (cancelled: CancellationException) { throw cancelled }
            catch (failure: Exception) { _state.value = _state.value.copy(loading = false, error = failure.toUserFacingMessage("Không mở được hội thoại. Chỉ bạn bè mới có thể bắt đầu chat.")) }
        }
    }

    fun openExisting(id: String, peer: PublicProfile?, title: String? = null, isGroup: Boolean = false) {
        val scope = activeAccountScope() ?: return
        openConversation(id, peer, title, isGroup, scope)
    }

    private fun openConversation(
        id: String,
        peer: PublicProfile?,
        title: String?,
        isGroup: Boolean,
        scope: CoroutineScope,
    ) {
        if (activeAccountScope() !== scope) return
        val resolvedPeer = peer ?: if (!isGroup) {
            _state.value.conversations.firstOrNull { it.first.id == id }?.second
        } else null
        messagesJob?.cancel()
        callLogsJob?.cancel()
        typingJob?.cancel()
        cachedRegularMessages = emptyList()
        cachedCallLogs = emptyList()
        callLogNextCursor = null
        canLoadMoreCallLogs = false
        _state.value = _state.value.copy(
            currentConversationId = id,
            currentConversationTitle = title ?: resolvedPeer?.displayName ?: resolvedPeer?.username,
            isCurrentConversationGroup = isGroup,
            currentPeer = resolvedPeer,
            messages = emptyList(),
            loading = true,
            error = null,
            messageLoadError = null,
            pendingClientMessageId = null,
            replyingTo = null,
            editingMessage = null,
            attachedFile = null,
            peerTypingName = null,
            canLoadMore = true,
        )

        // Mark as read and clear unreadCount locally
        _state.value = _state.value.copy(
            conversations = _state.value.conversations.map { pair ->
                if (pair.first.id == id) {
                    pair.copy(first = pair.first.copy(unreadCount = 0))
                } else pair
            }
        )
        scope.launch {
            try {
                conversationsRepository.markAsRead(id)
            } catch (_: Exception) {
            }
        }

        // Observe incoming messages
        messagesJob = scope.launch {
            conversationsRepository.observeMessages(id).catch { failure ->
                _state.value = _state.value.copy(
                    loading = false,
                    messageLoadError = failure.toUserFacingMessage("Không tải được tin nhắn. Kiểm tra quyền thành viên."),
                )
            }.collect { rawMessages ->
                val groupMembers = if (isGroup) {
                    tryOrElsePropagatingCancellation({ groupRepository?.getGroups() }) { null }
                        ?.firstOrNull { it.id == id }?.members?.associateBy { it.userId }.orEmpty()
                } else emptyMap()

                val messages = if (isGroup && groupMembers.isNotEmpty()) {
                    rawMessages.map { msg ->
                        if (msg.senderName.isNullOrBlank() && msg.senderId in groupMembers) {
                            val member = groupMembers[msg.senderId]
                            msg.copy(senderName = member?.displayName?.takeIf(String::isNotBlank) ?: member?.username)
                        } else msg
                    }
                } else rawMessages

                cachedRegularMessages = messages
                val merged = CallLogTimelineMerger.mergeIntoTimeline(cachedRegularMessages, cachedCallLogs)
                _state.value = _state.value.copy(messages = merged, loading = false, messageLoadError = null)
            }
        }

        // Load initial Call Logs (if backend REST endpoint is enabled) and observe realtime Socket.IO events
        if (callLogRepository != null) {
            if (callLogRepository.isBackendEndpointEnabled) {
                scope.launch {
                    val page = tryOrElsePropagatingCancellation({
                        callLogRepository.getCallLogs(id, limit = 30, beforeCursor = null)
                    }) { null }
                    if (page != null && _state.value.currentConversationId == id) {
                        cachedCallLogs = CallLogTimelineMerger.dedupeByCallId(cachedCallLogs, page.items)
                        callLogNextCursor = page.nextCursor
                        canLoadMoreCallLogs = page.hasMore
                        val merged = CallLogTimelineMerger.mergeIntoTimeline(cachedRegularMessages, cachedCallLogs)
                        _state.value = _state.value.copy(messages = merged)
                    }
                }
            }
            callLogsJob = scope.launch {
                callLogRepository.observeCallLogEvents(id).catch {
                    // Keep chat functional even if call-log socket stream is unavailable
                }.collect { event ->
                    if (_state.value.currentConversationId != id) return@collect
                    when (event) {
                        is CallLogSyncEvent.Upserted -> {
                            cachedCallLogs = CallLogTimelineMerger.dedupeByCallId(
                                cachedCallLogs,
                                listOf(event.callLog),
                            )
                            val merged = CallLogTimelineMerger.mergeIntoTimeline(cachedRegularMessages, cachedCallLogs)
                            _state.value = _state.value.copy(messages = merged)
                        }
                    }
                }
            }
        }

        // Observe typing indicators
        typingJob = scope.launch {
            conversationsRepository.observeTyping(id).collect { typingUser ->
                _state.value = _state.value.copy(peerTypingName = typingUser)
            }
        }
    }

    fun closeConversation() {
        messagesJob?.cancel()
        callLogsJob?.cancel()
        typingJob?.cancel()
        cachedRegularMessages = emptyList()
        cachedCallLogs = emptyList()
        callLogNextCursor = null
        canLoadMoreCallLogs = false
        _state.value = _state.value.copy(
            currentConversationId = null,
            currentConversationTitle = null,
            isCurrentConversationGroup = false,
            currentPeer = null,
            messages = emptyList(),
            error = null,
            messageLoadError = null,
            replyingTo = null,
            editingMessage = null,
            attachedFile = null,
            peerTypingName = null,
        )
        retryConversations()
    }

    fun retryMessages() {
        val id = _state.value.currentConversationId ?: return
        val scope = activeAccountScope() ?: return
        openConversation(
            id,
            _state.value.currentPeer,
            _state.value.currentConversationTitle,
            _state.value.isCurrentConversationGroup,
            scope
        )
    }

    fun createGroup(name: String, description: String, memberIds: List<String>, onCreated: (String) -> Unit = {}) {
        val scope = activeAccountScope() ?: return
        scope.launch {
            try {
                val group = groupRepository?.createGroup(name, description, memberIds)
                if (group != null && group.id.isNotBlank()) {
                    retryConversations()
                    val groupTitle = group.name.ifBlank { name.trim() }
                    openConversation(group.id, null, groupTitle, true, scope)
                    onCreated(group.id)
                } else {
                    _state.value = _state.value.copy(error = "Không nhận được thông tin nhóm từ máy chủ.")
                }
            } catch (failure: Exception) {
                _state.value = _state.value.copy(error = failure.toUserFacingMessage("Không tạo được nhóm trò chuyện."))
            }
        }
    }

    fun setReplyingTo(message: ChatMessage?) {
        _state.value = _state.value.copy(replyingTo = message, editingMessage = null)
    }

    fun setEditingMessage(message: ChatMessage?) {
        _state.value = _state.value.copy(
            editingMessage = message,
            replyingTo = null,
            text = message?.text.orEmpty(),
        )
    }

    fun setAttachedFile(file: AttachedFile?) {
        _state.value = _state.value.copy(attachedFile = file)
    }

    fun sendTyping(isTyping: Boolean) {
        val id = _state.value.currentConversationId ?: return
        val scope = activeAccountScope() ?: return
        scope.launch {
            conversationsRepository.sendTyping(id, isTyping)
        }
    }

    fun recallMessage(messageId: String) {
        val id = _state.value.currentConversationId ?: return
        val scope = activeAccountScope() ?: return
        scope.launch {
            try {
                conversationsRepository.recallMessage(id, messageId)
                _state.value = _state.value.copy(
                    messages = _state.value.messages.map { msg ->
                        if (msg.id == messageId) msg.copy(isRecalled = true, text = "Tin nhắn đã được thu hồi") else msg
                    }
                )
            } catch (failure: Exception) {
                _state.value = _state.value.copy(error = failure.toUserFacingMessage("Không thể thu hồi tin nhắn."))
            }
        }
    }

    fun pinMessage(messageId: String, pinned: Boolean) {
        val id = _state.value.currentConversationId ?: return
        val scope = activeAccountScope() ?: return
        scope.launch {
            try {
                conversationsRepository.pinMessage(id, messageId, pinned)
                _state.value = _state.value.copy(
                    messages = _state.value.messages.map { msg ->
                        if (msg.id == messageId) msg.copy(isPinned = pinned) else msg
                    }
                )
            } catch (failure: Exception) {
                _state.value = _state.value.copy(error = failure.toUserFacingMessage("Không thể cập nhật ghim tin nhắn."))
            }
        }
    }

    fun loadMoreMessages() {
        val id = _state.value.currentConversationId ?: return
        val scope = activeAccountScope() ?: return
        if (_state.value.isLoadingMore || !_state.value.canLoadMore) return
        val oldestRegular = cachedRegularMessages.firstOrNull()
            ?: _state.value.messages.firstOrNull { it.messageType != MessageType.CALL_LOG }
        if (oldestRegular == null && !canLoadMoreCallLogs) return

        scope.launch {
            _state.value = _state.value.copy(isLoadingMore = true)
            try {
                val olderRegular = if (oldestRegular != null) {
                    conversationsRepository.loadMoreMessages(id, beforeMessageId = oldestRegular.id, limit = 30)
                } else {
                    emptyList()
                }
                val existingIds = cachedRegularMessages.map { it.id }.toSet()
                val newUniqueRegular = olderRegular.filter { it.id !in existingIds }
                if (newUniqueRegular.isNotEmpty()) {
                    cachedRegularMessages = newUniqueRegular + cachedRegularMessages
                }

                var newCallLogsAdded = false
                if (callLogRepository != null && callLogRepository.isBackendEndpointEnabled && canLoadMoreCallLogs) {
                    val callPage = tryOrElsePropagatingCancellation({
                        callLogRepository.getCallLogs(id, limit = 30, beforeCursor = callLogNextCursor)
                    }) { null }
                    if (callPage != null) {
                        val prevCount = cachedCallLogs.size
                        cachedCallLogs = CallLogTimelineMerger.dedupeByCallId(cachedCallLogs, callPage.items)
                        callLogNextCursor = callPage.nextCursor
                        canLoadMoreCallLogs = callPage.hasMore
                        newCallLogsAdded = cachedCallLogs.size > prevCount
                    }
                }

                val hasMore = newUniqueRegular.isNotEmpty() || canLoadMoreCallLogs
                if (!hasMore && !newCallLogsAdded && newUniqueRegular.isEmpty()) {
                    _state.value = _state.value.copy(isLoadingMore = false, canLoadMore = false)
                } else {
                    val merged = CallLogTimelineMerger.mergeIntoTimeline(cachedRegularMessages, cachedCallLogs)
                    _state.value = _state.value.copy(
                        messages = merged,
                        isLoadingMore = false,
                        canLoadMore = hasMore,
                    )
                }
            } catch (failure: Exception) {
                _state.value = _state.value.copy(isLoadingMore = false)
            }
        }
    }

    private suspend fun getPublicProfileOrNull(uid: String): PublicProfile? =
        tryOrElsePropagatingCancellation({ socialRepository.getPublicProfile(uid) }) { null }

    fun changeText(text: String) {
        val current = _state.value
        _state.value = current.copy(
            text = text,
            error = null,
            pendingClientMessageId = if (text == current.text) current.pendingClientMessageId else null,
        )
        if (text.isNotBlank()) {
            sendTyping(true)
        }
    }

    fun send() {
        val scope = activeAccountScope() ?: return
        scope.launch {
            val id = _state.value.currentConversationId ?: return@launch
            val editing = _state.value.editingMessage
            val text = _state.value.text.trim()
            val attached = _state.value.attachedFile

            if (editing != null) {
                // Editing existing message
                if (text.isEmpty()) {
                    _state.value = _state.value.copy(error = "Nội dung chỉnh sửa không được để trống.")
                    return@launch
                }
                _state.value = _state.value.copy(sending = true, error = null)
                try {
                    conversationsRepository.editMessage(id, editing.id, text)
                    _state.value = _state.value.copy(
                        text = "",
                        editingMessage = null,
                        sending = false,
                        messages = _state.value.messages.map { msg ->
                            if (msg.id == editing.id) msg.copy(text = text, isEdited = true) else msg
                        }
                    )
                } catch (failure: Exception) {
                    _state.value = _state.value.copy(sending = false, error = failure.toUserFacingMessage("Không thể lưu chỉnh sửa."))
                }
                return@launch
            }

            if (text.isEmpty() && attached == null) {
                _state.value = _state.value.copy(error = "Nhập nội dung tin nhắn hoặc chọn tệp đính kèm trước khi gửi.")
                return@launch
            }
            if (text.length > 5000) {
                _state.value = _state.value.copy(error = "Tin nhắn tối đa 5.000 ký tự.")
                return@launch
            }

            val clientMessageId = _state.value.pendingClientMessageId ?: UUID.randomUUID().toString()
            _state.value = _state.value.copy(sending = true, error = null, pendingClientMessageId = clientMessageId)

            try {
                val replyId = _state.value.replyingTo?.id
                if (attached != null && conversationsRepository is BackendConversationRepository) {
                    conversationsRepository.sendAttachmentMessage(
                        conversationId = id,
                        senderUid = user.uid,
                        text = text,
                        clientMessageId = clientMessageId,
                        fileName = attached.fileName,
                        mediaType = attached.mediaType,
                        bytes = attached.bytes,
                        replyToId = replyId,
                    )
                } else if (attached != null) {
                    val attachmentUrl = conversationsRepository.uploadAttachment(
                        id,
                        attached.fileName,
                        attached.mediaType,
                        attached.bytes
                    )
                    conversationsRepository.sendMessage(id, user.uid, text, clientMessageId)
                } else if (conversationsRepository is BackendConversationRepository) {
                    conversationsRepository.sendMessageWithExtras(
                        id,
                        user.uid,
                        text,
                        clientMessageId,
                        replyToId = replyId,
                    )
                } else {
                    conversationsRepository.sendMessage(id, user.uid, text, clientMessageId)
                }

                sendTyping(false)
                _state.value = _state.value.copy(
                    text = "",
                    sending = false,
                    pendingClientMessageId = null,
                    replyingTo = null,
                    attachedFile = null,
                )
            } catch (cancelled: CancellationException) { throw cancelled }
            catch (failure: Exception) {
                _state.value = _state.value.copy(
                    sending = false,
                    error = failure.toUserFacingMessage("Không gửi được tin nhắn. Nội dung vẫn được giữ để thử lại.")
                )
            }
        }
    }

    fun deleteConversation(conversationId: String, onComplete: (Boolean) -> Unit) {
        val scope = activeAccountScope() ?: return
        scope.launch {
            val success = tryOrElsePropagatingCancellation({
                conversationsRepository.deleteConversation(conversationId)
            }) { false }
            if (success) {
                closeConversation()
                retryConversations()
            }
            onComplete(success)
        }
    }

    fun blockUser(userId: String, socialRepo: com.chatflow.android.data.backend.BackendSocialRepository?, onComplete: (Boolean, String) -> Unit) {
        val scope = activeAccountScope() ?: return
        scope.launch {
            try {
                val res = socialRepo?.blockUser(userId)
                onComplete(true, res?.message ?: "Đã chặn người dùng")
            } catch (e: Exception) {
                onComplete(false, e.toUserFacingMessage("Không thể chặn người dùng."))
            }
        }
    }

    override fun onCleared() {
        stopListening()
        super.onCleared()
    }

    companion object {
        fun factory(
            user: ChatUser,
            conversations: ConversationRepository,
            social: SocialRepository,
            groupRepository: BackendGroupRepository? = null,
            callLogRepository: CallLogRepository? = null,
        ) = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T =
                ChatViewModel(
                    user = user,
                    conversationsRepository = conversations,
                    socialRepository = social,
                    groupRepository = groupRepository,
                    callLogRepository = callLogRepository,
                ) as T
        }
    }
}
