package com.chatflow.android.domain.auth

data class AuthSession(
    val user: ChatUser,
    val profileSynced: Boolean,
    val profileSyncMessage: String? = null,
)
