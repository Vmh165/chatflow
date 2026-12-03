package com.chatflow.android.domain.profile

data class UserProfile(
    val uid: String,
    val displayName: String,
    val email: String,
    val bio: String,
    val createdAtEpochMillis: Long?,
)
