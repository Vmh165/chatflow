package com.chatflow.android.domain.auth

data class ChatUser(
    val uid: String,
    val email: String,
    val displayName: String,
    val provider: AuthProvider = AuthProvider.BACKEND,
)

enum class AuthProvider { BACKEND }
