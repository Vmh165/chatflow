package com.chatflow.android.data.backend

import android.content.Context
import com.chatflow.android.BuildConfig
import com.chatflow.android.domain.chat.ChatMessage
import com.chatflow.android.domain.chat.Conversation
import com.chatflow.android.domain.chat.ConversationRepository
import com.chatflow.android.domain.chat.MessageType
import io.socket.client.IO
import io.socket.client.Socket
import io.socket.emitter.Emitter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.buffer
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone

class BackendConversationRepository internal constructor(
    private val api: BackendApiClient,
    private val socketProvider: () -> Socket?,
) : ConversationRepository {
    @Volatile private var socket: Socket? = null

    constructor(context: Context) : this(context.applicationContext, BackendSessionStore(context.applicationContext))

    private constructor(context: Context, sessions: BackendSessionStore) : this(
        BackendApiClient(BuildConfig.CHATFLOW_API_BASE_URL, sessions),
        {
            val token = sessions.accessToken()
            if (token.isNullOrBlank()) null else runCatching {
                IO.socket(
                    BuildConfig.CHATFLOW_API_BASE_URL,
                    IO.Options.builder().setAuth(mapOf("token" to token)).setReconnection(true).build(),
                )
            }.getOrNull()
        },
    )

    fun sharedSocket(): Socket? = activeSocket()

    override fun observeConversations(userId: String): Flow<List<Conversation>> = callbackFlow {
        val socket = activeSocket()
        // Các event khiến danh sách conversation cần refresh ngay
        val refreshEvents = listOf(
            "new_message", "message_new",
            "message_read", "conversation_read",
            "message_recalled", "message_recall",
            "message_edited", "message_edit",
            "user_status",
        )
        val listeners = refreshEvents.associateWith {
            Emitter.Listener { _ ->
                // Trigger refresh immediately upon socket event
                trySend(Unit)
            }
        }
        val onConnect = Emitter.Listener { trySend(Unit) }
        if (socket != null) {
            listeners.forEach { (event, listener) -> socket.on(event, listener) }
            socket.on(Socket.EVENT_CONNECT, onConnect)
            if (!socket.connected()) socket.connect()
        }
        // Initial fetch
        trySend(Unit)
        // Background poll fallback — only fires when socket is disconnected
        val timer = launch {
            while (isActive) {
                delay(POLL_INTERVAL_MS)
                if (socket == null || !socket.connected()) {
                    trySend(Unit)
                }
            }
        }
        awaitClose {
            timer.cancel()
            listeners.forEach { (event, listener) -> socket?.off(event, listener) }
            socket?.off(Socket.EVENT_CONNECT, onConnect)
        }
    }.buffer(1).map {
        val response = withContext(Dispatchers.IO) {
            api.get("/api/chat/conversations", mapOf("limit" to "100"))
        }
        response.optJSONArray("conversations")?.let { array ->
            (0 until array.length()).mapNotNull { index ->
                array.optJSONObject(index)?.toConversation(userId)
            }
        }.orEmpty()
    }

    override fun observeMessages(conversationId: String, limit: Long): Flow<List<ChatMessage>> = callbackFlow {
        val socket = activeSocket()
        val refreshEvents = listOf(
            "new_message",
            "message_new",
            "message_delivery_updated",
            "message_read",
            "conversation_read",
            "message_edited",
            "message_edit",
            "message_recalled",
            "message_recall",
            "message_pin_updated",
        )
        val listeners = refreshEvents.associateWith {
            Emitter.Listener { args ->
                val payload = args.firstOrNull() as? JSONObject
                if (payload?.optString("conversationId") == conversationId) trySend(Unit)
            }
        }
        val joinOnConnect = Emitter.Listener {
            socket?.emit("join_conversation", JSONObject().put("conversationId", conversationId))
            trySend(Unit)
        }
        if (socket != null) {
            listeners.forEach { (event, listener) -> socket.on(event, listener) }
            socket.on(Socket.EVENT_CONNECT, joinOnConnect)
            if (!socket.connected()) socket.connect() else joinOnConnect.call()
        }
        trySend(Unit)
        val timer = launch {
            while (isActive) {
                delay(POLL_INTERVAL_MS)
                // Only poll as fallback when socket is not connected
                if (socket == null || !socket.connected()) {
                    trySend(Unit)
                }
            }
        }
        awaitClose {
            timer.cancel()
            listeners.forEach { (event, listener) -> socket?.off(event, listener) }
            socket?.off(Socket.EVENT_CONNECT, joinOnConnect)
            socket?.emit("leave_conversation", JSONObject().put("conversationId", conversationId))
        }
    }.buffer(1).map {
        val response = withContext(Dispatchers.IO) {
            api.get(
                "/api/chat/conversations/$conversationId/messages",
                mapOf("limit" to limit.coerceIn(1, 100).toString()),
            )
        }
        response.optJSONArray("messages")?.let { array ->
            (0 until array.length()).mapNotNull { index -> array.optJSONObject(index)?.toChatMessage() }
        }.orEmpty()
    }

    override suspend fun openDirectConversation(currentUid: String, friendUid: String): String {
        val result = withContext(Dispatchers.IO) {
            api.post("/api/chat/direct", JSONObject().put("friendId", friendUid))
        }
        return result.getJSONObject("conversation").getString("id")
    }

    override suspend fun sendMessage(
        conversationId: String,
        senderUid: String,
        text: String,
        clientMessageId: String,
    ) {
        withContext(Dispatchers.IO) {
            api.post(
                "/api/chat/conversations/$conversationId/messages",
                JSONObject().put("content", text.trim()).put("clientMessageId", clientMessageId),
            )
        }
    }

    suspend fun sendMessageWithExtras(
        conversationId: String,
        senderUid: String,
        text: String,
        clientMessageId: String,
        replyToId: String? = null,
        attachmentUrl: String? = null,
        attachmentName: String? = null,
    ) {
        withContext(Dispatchers.IO) {
            val payload = JSONObject()
                .put("content", text.trim())
                .put("clientMessageId", clientMessageId)
            if (!replyToId.isNullOrBlank()) payload.put("replyToId", replyToId)
            if (!attachmentUrl.isNullOrBlank()) {
                payload.put("attachmentUrl", attachmentUrl)
                if (!attachmentName.isNullOrBlank()) payload.put("attachmentName", attachmentName)
            }
            api.post("/api/chat/conversations/$conversationId/messages", payload)
        }
    }

    override suspend fun editMessage(conversationId: String, messageId: String, newContent: String) {
        withContext(Dispatchers.IO) {
            val payload = JSONObject().put("content", newContent.trim())
            // Contract: PATCH /api/chat/conversations/:id/messages/:messageId
            api.patch("/api/chat/conversations/$conversationId/messages/$messageId", payload)
        }
    }

    override suspend fun recallMessage(conversationId: String, messageId: String) {
        withContext(Dispatchers.IO) {
            // Contract: DELETE /api/chat/conversations/:id/messages/:messageId
            api.delete("/api/chat/conversations/$conversationId/messages/$messageId")
        }
    }

    override suspend fun pinMessage(conversationId: String, messageId: String, pinned: Boolean) {
        withContext(Dispatchers.IO) {
            // Contract: PATCH /api/chat/conversations/:id/messages/:messageId/pin
            val payload = JSONObject().put("pinned", pinned)
            api.patch("/api/chat/conversations/$conversationId/messages/$messageId/pin", payload)
        }
    }

    override suspend fun uploadAttachment(
        conversationId: String,
        fileName: String,
        mediaType: String,
        bytes: ByteArray,
    ): String? = withContext(Dispatchers.IO) {
        require(bytes.isNotEmpty()) { "Attachment bytes must not be empty" }
        val rawName = fileName.substringAfterLast('/').substringAfterLast('\\').takeIf(String::isNotBlank)
            ?: "attachment"
        val ext = when {
            mediaType.contains("png", ignoreCase = true) -> ".png"
            mediaType.contains("gif", ignoreCase = true) -> ".gif"
            mediaType.contains("webp", ignoreCase = true) -> ".webp"
            mediaType.contains("jpeg", ignoreCase = true) || mediaType.contains("jpg", ignoreCase = true) -> ".jpg"
            mediaType.contains("pdf", ignoreCase = true) -> ".pdf"
            else -> ""
        }
        val safeFileName = if (rawName.contains('.')) rawName else "$rawName$ext"

        // Backend supports dedicated POST /api/chat/attachments, fallback to /api/chat/conversations/:id/messages
        val response = try {
            api.postMultipart(
                "/api/chat/attachments",
                "file", safeFileName, mediaType, bytes,
            )
        } catch (e: Exception) {
            api.postMultipart(
                "/api/chat/conversations/$conversationId/messages",
                "file", safeFileName, mediaType, bytes,
            )
        }
        // Try common response shapes: attachment.url, url, message.attachmentUrl
        response.optJSONObject("attachment")?.optString("url")?.takeIf(String::isNotBlank)
            ?: response.optString("url").takeIf(String::isNotBlank)
            ?: response.optJSONObject("message")?.optString("attachmentUrl")?.takeIf(String::isNotBlank)
            ?: response.optJSONObject("message")?.optJSONObject("attachment")?.optString("url")?.takeIf(String::isNotBlank)
            ?: response.optString("attachmentUrl").takeIf(String::isNotBlank)
    }

    override suspend fun downloadAttachment(attachmentUrl: String): ByteArray = withContext(Dispatchers.IO) {
        require(attachmentUrl.isNotBlank()) { "Attachment URL must not be blank" }
        api.getAttachmentBytes(attachmentUrl).bytes
    }

    suspend fun sendAttachmentMessage(
        conversationId: String,
        senderUid: String,
        text: String,
        clientMessageId: String,
        fileName: String,
        mediaType: String,
        bytes: ByteArray,
        replyToId: String? = null,
    ): Unit = withContext(Dispatchers.IO) {
        require(bytes.isNotEmpty()) { "Attachment bytes must not be empty" }
        val rawName = fileName.substringAfterLast('/').substringAfterLast('\\').takeIf(String::isNotBlank)
            ?: "attachment"
        val ext = when {
            mediaType.contains("png", ignoreCase = true) -> ".png"
            mediaType.contains("gif", ignoreCase = true) -> ".gif"
            mediaType.contains("webp", ignoreCase = true) -> ".webp"
            mediaType.contains("jpeg", ignoreCase = true) || mediaType.contains("jpg", ignoreCase = true) -> ".jpg"
            mediaType.contains("pdf", ignoreCase = true) -> ".pdf"
            else -> ""
        }
        val safeFileName = if (rawName.contains('.')) rawName else "$rawName$ext"

        val fields = mutableMapOf<String, String>()
        if (text.isNotBlank()) fields["content"] = text.trim()
        if (clientMessageId.isNotBlank()) fields["clientMessageId"] = clientMessageId
        if (!replyToId.isNullOrBlank()) fields["replyToId"] = replyToId

        try {
            api.postMultipart(
                "/api/chat/conversations/$conversationId/messages",
                "file", safeFileName, mediaType, bytes,
                formFields = fields,
            )
        } catch (e: Exception) {
            // Fallback: 2-step upload (POST /api/chat/attachments -> POST JSON message)
            val uploadRes = api.postMultipart(
                "/api/chat/attachments",
                "file", safeFileName, mediaType, bytes,
            )
            val url = uploadRes.optJSONObject("attachment")?.optString("url")
                ?: uploadRes.optString("url")
            val payload = JSONObject()
                .put("content", text.trim())
                .put("clientMessageId", clientMessageId)
            if (!url.isNullOrBlank()) payload.put("attachmentUrl", url)
            if (!replyToId.isNullOrBlank()) payload.put("replyToId", replyToId)
            api.post("/api/chat/conversations/$conversationId/messages", payload)
        }
    }

    override suspend fun sendTyping(conversationId: String, isTyping: Boolean) {
        // Contract: emit "typing" with { conversationId, isTyping: Boolean }
        socket?.emit("typing", JSONObject().put("conversationId", conversationId).put("isTyping", isTyping))
    }

    override fun observeTyping(conversationId: String): Flow<String?> = callbackFlow {
        val socket = activeSocket()
        // Contract: listen to single "typing" event with { conversationId, isTyping, userId?, displayName? }
        val onTyping = Emitter.Listener { args ->
            val payload = args.firstOrNull() as? JSONObject
            if (payload?.optString("conversationId") == conversationId) {
                val isTyping = payload.optBoolean("isTyping", false)
                if (isTyping) {
                    val username = payload.optString("displayName").takeIf(String::isNotBlank)
                        ?: payload.optString("username").takeIf(String::isNotBlank)
                        ?: payload.optJSONObject("user")?.optString("displayName")
                        ?: "Ai đó"
                    trySend(username)
                } else {
                    trySend(null)
                }
            }
        }
        socket?.on("typing", onTyping)
        awaitClose {
            socket?.off("typing", onTyping)
        }
    }

    /**
     * Contract: listen to "user_status" event with { userId: String, status: String }
     */
    override fun observeUserStatus(): Flow<Pair<String, String>> = callbackFlow {
        val socket = activeSocket()
        val onUserStatus = Emitter.Listener { args ->
            val payload = args.firstOrNull() as? JSONObject ?: return@Listener
            val userId = payload.optString("userId").takeIf(String::isNotBlank) ?: return@Listener
            val status = payload.optString("status").takeIf(String::isNotBlank) ?: return@Listener
            trySend(userId to status)
        }
        socket?.on("user_status", onUserStatus)
        awaitClose {
            socket?.off("user_status", onUserStatus)
        }
    }

    override suspend fun markAsRead(conversationId: String) {
        withContext(Dispatchers.IO) {
            // Contract: POST /api/chat/conversations/:id/read
            runCatching {
                api.post("/api/chat/conversations/$conversationId/read")
            }
        }
    }

    override suspend fun deleteConversation(conversationId: String): Boolean = withContext(Dispatchers.IO) {
        runCatching {
            // Try standard DELETE /api/chat/conversations/:id
            api.delete("/api/chat/conversations/$conversationId")
            true
        }.getOrElse { false }
    }

    override suspend fun loadMoreMessages(
        conversationId: String,
        beforeMessageId: String?,
        limit: Long,
    ): List<ChatMessage> = withContext(Dispatchers.IO) {
        val query = mutableMapOf("limit" to limit.coerceIn(1, 100).toString())
        if (!beforeMessageId.isNullOrBlank()) query["before"] = beforeMessageId
        val response = api.get("/api/chat/conversations/$conversationId/messages", query)
        response.optJSONArray("messages")?.let { array ->
            (0 until array.length()).mapNotNull { index -> array.optJSONObject(index)?.toChatMessage() }
        }.orEmpty()
    }

    fun close() {
        socket?.disconnect()
        socket?.close()
        socket = null
    }

    @Synchronized
    private fun activeSocket(): Socket? {
        socket?.let { return it }
        return socketProvider()?.also { socket = it }
    }

    private fun JSONObject.toConversation(currentUserId: String = ""): Conversation {
        val members = optJSONArray("members")
        val memberIds = members?.let { array ->
            (0 until array.length()).mapNotNull { array.optJSONObject(it)?.optJSONObject("user")?.optString("id")?.takeIf(String::isNotBlank) }
        }.orEmpty()
        val lastMessage = optJSONArray("messages")?.optJSONObject(0)
        val type = optString("type")
        val isGroup = type.equals("GROUP", ignoreCase = true) || optBoolean("isGroup", false)
        val name = optString("name").takeIf { it.isNotBlank() }

        // Tính unreadCount từ members[].lastReadAt và messages[] của current user
        val unread = run {
            // Backend có thể trả trực tiếp unreadCount
            val directUnread = optInt("unreadCount", -1).takeIf { it >= 0 }
                ?: optInt("unread", -1).takeIf { it >= 0 }
            if (directUnread != null) return@run directUnread

            // Tính từ lastReadAt của current user
            if (currentUserId.isBlank() || members == null) return@run 0
            var myLastReadAt: String? = null
            for (i in 0 until members.length()) {
                val m = members.optJSONObject(i) ?: continue
                val uid = m.optJSONObject("user")?.optString("id") ?: m.optString("userId")
                if (uid == currentUserId) {
                    myLastReadAt = m.optString("lastReadAt").takeIf { it.isNotBlank() && it != "null" }
                    break
                }
            }
            val sdf = java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSSXXX", java.util.Locale.US).apply {
                timeZone = java.util.TimeZone.getTimeZone("UTC")
            }
            val lastReadMillis = myLastReadAt?.let { runCatching { sdf.parse(it)?.time }.getOrNull() } ?: 0L
            val messagesArray = optJSONArray("messages") ?: return@run 0
            var count = 0
            for (i in 0 until messagesArray.length()) {
                val msg = messagesArray.optJSONObject(i) ?: continue
                val senderId = msg.optString("senderId").takeIf(String::isNotBlank)
                    ?: msg.optJSONObject("sender")?.optString("id")
                if (senderId == currentUserId) continue // bỏ qua tin mình gửi
                val createdAt = msg.optString("createdAt").takeIf { it.isNotBlank() && it != "null" }
                val msgMillis = createdAt?.let { runCatching { sdf.parse(it)?.time }.getOrNull() } ?: 0L
                if (msgMillis > lastReadMillis) count++
            }
            count
        }

        val lastMessageContent = lastMessage?.optString("content")?.takeIf { it.isNotBlank() }
            ?: if (lastMessage?.optString("attachmentUrl")?.isNotBlank() == true ||
                lastMessage?.optJSONObject("attachment") != null
            ) "[Tệp đính kèm]" else ""

        return Conversation(
            id = getString("id"),
            memberIds = memberIds,
            createdAtEpochMillis = optString("createdAt").toEpochMillis(),
            updatedAtEpochMillis = optString("updatedAt").toEpochMillis(),
            lastMessage = lastMessageContent,
            lastSenderId = lastMessage?.optString("senderId")?.takeIf(String::isNotBlank)
                ?: lastMessage?.optJSONObject("sender")?.optString("id").orEmpty(),
            name = name,
            isGroup = isGroup,
            unreadCount = unread,
        )
    }

    private fun JSONObject.toChatMessage(): ChatMessage? {
        val id = optString("id").takeIf(String::isNotBlank) ?: return null
        val status = optString("status")
        val isRecalled = status.equals("DELETED", ignoreCase = true) || optBoolean("isRecalled", false)
        val isEdited = optBoolean("isEdited", false) || (optString("updatedAt").takeIf { it.isNotBlank() && it != "null" } != null && optString("updatedAt") != optString("createdAt"))
        val isPinned = optBoolean("isPinned", false)
        val replyTo = optJSONObject("replyTo") ?: optJSONObject("parentMessage")
        val replyToId = replyTo?.optString("id") ?: optString("replyToId").takeIf { it.isNotBlank() && it != "null" }
        val replyToText = replyTo?.optString("content") ?: optString("replyToText").takeIf { it.isNotBlank() && it != "null" }
        val attachment = optJSONObject("attachment")
        // Raw value from Backend: may be a bare filename (UUID.ext), a path (/uploads/uuid.ext),
        // or already a full URL. We normalise to the confirmed download endpoint:
        // GET /api/chat/files/:filename  (requires Bearer token)
        val rawAttachmentUrl = attachment?.optString("url") ?: optString("attachmentUrl").takeIf { it.isNotBlank() && it != "null" }
        val attachmentUrl: String? = rawAttachmentUrl?.let { raw ->
            when {
                // Already a full http(s) URL — keep as-is (Backend may serve it directly)
                raw.startsWith("http://") || raw.startsWith("https://") -> raw
                // Path already starts with /api — keep as-is
                raw.startsWith("/api/") -> raw
                // Extract just the filename and build the confirmed path
                else -> {
                    val filename = raw.substringAfterLast('/').substringAfterLast('\\')
                    if (filename.isNotBlank()) "/api/chat/files/$filename" else null
                }
            }
        }
        val rawName = attachment?.optString("fileName") ?: optString("attachmentName").takeIf { it.isNotBlank() && it != "null" }
        val attachmentName = rawName
            ?: rawAttachmentUrl?.substringAfterLast('/')?.substringAfterLast('\\')?.takeIf { it.isNotBlank() }
        val attachmentType = attachment?.optString("type") ?: attachment?.optString("mimeType")
            ?: optString("attachmentType").takeIf { it.isNotBlank() && it != "null" }
        val attachmentSize = attachment?.optLong("size", 0L)?.takeIf { it > 0 }
            ?: optLong("attachmentSize", 0L).takeIf { it > 0 }

        val content = if (isRecalled) "Tin nhắn đã được thu hồi" else optString("content")
        val senderObj = optJSONObject("sender") ?: optJSONObject("user")
        val senderId = optString("senderId").takeIf(String::isNotBlank)
            ?: senderObj?.optString("id").orEmpty()
        val senderName = senderObj?.optString("displayName")?.takeIf(String::isNotBlank)
            ?: senderObj?.optString("username")?.takeIf(String::isNotBlank)
            ?: optString("senderName").takeIf(String::isNotBlank)
        val senderAvatar = senderObj?.optString("avatarUrl").takeIf { !it.isNullOrBlank() && it != "null" }

        val rawType = optString("messageType").takeIf { it.isNotBlank() && it != "null" }
            ?: optString("type").takeIf { it.isNotBlank() && it != "null" }
        val callLogObj = optJSONObject("callLog")
        val parsedCallLog = callLogObj?.let {
            CallLogJsonParser.parseCallLog(
                it,
                fallbackConversationId = optString("conversationId").takeIf { c -> c.isNotBlank() && c != "null" },
            )
        }
        val messageType = when {
            rawType.equals("CALL_LOG", ignoreCase = true) && parsedCallLog != null -> MessageType.CALL_LOG
            rawType.equals("SYSTEM", ignoreCase = true) && parsedCallLog != null -> MessageType.CALL_LOG
            rawType.equals("SYSTEM", ignoreCase = true) -> MessageType.SYSTEM
            else -> MessageType.TEXT
        }

        return ChatMessage(
            id = if (messageType == MessageType.CALL_LOG && parsedCallLog != null) parsedCallLog.systemMessageId else id,
            senderId = senderId,
            senderName = senderName,
            senderAvatarUrl = senderAvatar,
            text = content,
            createdAtEpochMillis = optString("createdAt").toEpochMillis(),
            isEdited = isEdited,
            isRecalled = isRecalled,
            isPinned = isPinned,
            replyToId = replyToId,
            replyToText = replyToText,
            attachmentUrl = attachmentUrl,
            attachmentName = attachmentName,
            status = status,
            attachmentType = attachmentType,
            attachmentSize = attachmentSize,
            messageType = messageType,
            callLog = parsedCallLog,
        )
    }

    private fun String?.toEpochMillis(): Long? {
        if (this.isNullOrBlank() || this == "null") return null
        return runCatching {
            SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSSXXX", Locale.US).apply {
                timeZone = TimeZone.getTimeZone("UTC")
                isLenient = false
            }.parse(this)?.time ?: SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ssXXX", Locale.US).apply {
                timeZone = TimeZone.getTimeZone("UTC")
                isLenient = false
            }.parse(this)?.time
        }.getOrNull()
    }

    companion object {
        private const val POLL_INTERVAL_MS = 30_000L
    }
}
