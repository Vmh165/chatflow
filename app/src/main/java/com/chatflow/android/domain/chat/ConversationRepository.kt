package com.chatflow.android.domain.chat

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow

interface ConversationRepository {
    fun observeConversations(userId: String): Flow<List<Conversation>>
    fun observeMessages(conversationId: String, limit: Long = 50): Flow<List<ChatMessage>>
    suspend fun openDirectConversation(currentUid: String, friendUid: String): String
    suspend fun sendMessage(
        conversationId: String,
        senderUid: String,
        text: String,
        clientMessageId: String,
    )

    // Extended capabilities with default implementations for backward compatibility
    suspend fun editMessage(conversationId: String, messageId: String, newContent: String) {}
    suspend fun recallMessage(conversationId: String, messageId: String) {}
    suspend fun pinMessage(conversationId: String, messageId: String, pinned: Boolean) {}
    suspend fun uploadAttachment(conversationId: String, fileName: String, mediaType: String, bytes: ByteArray): String? = null
    suspend fun downloadAttachment(attachmentUrl: String): ByteArray = byteArrayOf()
    suspend fun sendTyping(conversationId: String, isTyping: Boolean) {}
    fun observeTyping(conversationId: String): Flow<String?> = emptyFlow()
    suspend fun markAsRead(conversationId: String) {}
    suspend fun loadMoreMessages(conversationId: String, beforeMessageId: String? = null, limit: Long = 50): List<ChatMessage> = emptyList()
    suspend fun deleteConversation(conversationId: String): Boolean = false
    fun observeUserStatus(): Flow<Pair<String, String>> = emptyFlow()
}
