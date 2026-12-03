package com.chatflow.android.domain.social

import kotlinx.coroutines.flow.Flow

interface SocialRepository {
    suspend fun claimUsername(uid: String, username: String, displayName: String): PublicProfile
    suspend fun findByUsername(username: String): PublicProfile?
    suspend fun getPublicProfile(uid: String): PublicProfile?
    fun observeRequests(uid: String, outgoing: Boolean): Flow<List<FriendRequest>>
    fun observeFriends(uid: String): Flow<List<Friend>>
    suspend fun sendRequest(fromUid: String, toUid: String)
    suspend fun respondToRequest(request: FriendRequest, accept: Boolean)
}
