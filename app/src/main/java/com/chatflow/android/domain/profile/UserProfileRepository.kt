package com.chatflow.android.domain.profile

import com.chatflow.android.domain.auth.ChatUser

interface UserProfileRepository {
    suspend fun ensureProfile(user: ChatUser): UserProfile
    suspend fun getProfile(uid: String): UserProfile?
}
