package com.chatflow.android.domain.chat

enum class MessageType {
    TEXT,
    CALL_LOG,
    SYSTEM,
}

data class ChatMessage(
    val id: String,
    val senderId: String,
    val text: String,
    val createdAtEpochMillis: Long?,
    val isEdited: Boolean = false,
    val isRecalled: Boolean = false,
    val isPinned: Boolean = false,
    val replyToId: String? = null,
    val replyToText: String? = null,
    val attachmentUrl: String? = null,
    val attachmentName: String? = null,
    val status: String? = null,
    val deliveryStatus: String = "SENT",
    val senderName: String? = null,
    val senderAvatarUrl: String? = null,
    val attachmentType: String? = null,
    val attachmentSize: Long? = null,
    val messageType: MessageType = MessageType.TEXT,
    val callLog: CallLog? = null,
)
