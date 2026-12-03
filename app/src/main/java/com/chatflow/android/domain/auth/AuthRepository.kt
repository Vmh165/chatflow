package com.chatflow.android.domain.auth

import kotlinx.coroutines.flow.Flow
import com.chatflow.android.domain.profile.UserProfile

interface AuthRepository {
    val currentUser: Flow<ChatUser?>

    suspend fun register(displayName: String, email: String, password: String): AuthSession
    suspend fun register(username: String, displayName: String, email: String, password: String): AuthSession =
        register(displayName, email, password)
    suspend fun signIn(email: String, password: String): AuthSession
    suspend fun syncProfile(user: ChatUser): AuthSession
    suspend fun getProfile(uid: String): UserProfile?
    suspend fun updateProfile(user: ChatUser, displayName: String, bio: String): UserProfile
    suspend fun sendPasswordReset(email: String)
    fun signOut()
}
