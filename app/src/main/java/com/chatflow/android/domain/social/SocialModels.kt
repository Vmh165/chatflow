package com.chatflow.android.domain.social

data class PublicProfile(val uid: String, val username: String, val displayName: String, val avatarUrl: String? = null)

data class FriendRequest(
    val id: String,
    val senderId: String,
    val recipientId: String,
    val status: String,
    val createdAtEpochMillis: Long?,
)

data class Friend(val uid: String, val sinceEpochMillis: Long?)

fun normalizeUsername(value: String): String = value.trim().replace(Regex("\\s+"), "").removePrefix("@").lowercase()
