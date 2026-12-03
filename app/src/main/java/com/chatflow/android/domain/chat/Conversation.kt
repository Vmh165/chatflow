package com.chatflow.android.domain.chat

data class Conversation(
    val id: String,
    val memberIds: List<String>,
    val createdAtEpochMillis: Long?,
    val updatedAtEpochMillis: Long?,
    val lastMessage: String = "",
    val lastSenderId: String = "",
    val name: String? = null,
    val isGroup: Boolean = false,
    val unreadCount: Int = 0,
)
