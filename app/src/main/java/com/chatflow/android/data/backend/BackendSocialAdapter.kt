package com.chatflow.android.data.backend

import com.chatflow.android.domain.social.Friend
import com.chatflow.android.domain.social.FriendRequest
import com.chatflow.android.domain.social.PublicProfile
import com.chatflow.android.domain.social.SocialRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.withContext

internal class BackendSocialAdapter(private val backend: BackendSocialRepository) : SocialRepository {
    @Volatile private var friendCache: List<BackendFriend>? = null
    @Volatile private var friendsLoadedAt = 0L

    override suspend fun claimUsername(uid: String, username: String, displayName: String): PublicProfile =
        throw UnsupportedOperationException("Backend usernames are assigned during registration.")

    override suspend fun findByUsername(username: String): PublicProfile? = withContext(Dispatchers.IO) {
        backend.searchUsers(username.trim().removePrefix("@").takeIf { it.length >= 2 } ?: return@withContext null, limit = 100)
            .users.firstOrNull { it.username.equals(username.trim().removePrefix("@"), ignoreCase = true) }
            ?.toPublicProfile()
    }

    override suspend fun getPublicProfile(uid: String): PublicProfile? =
        loadFriends().firstOrNull { it.id == uid }?.toPublicProfile()

    override fun observeRequests(uid: String, outgoing: Boolean): Flow<List<FriendRequest>> = flow {
        while (true) {
            emit((if (outgoing) backend.getOutgoingRequests() else backend.getIncomingRequests()).map { it.toDomain() })
            delay(POLL_INTERVAL_MS)
        }
    }.flowOn(Dispatchers.IO)

    override fun observeFriends(uid: String): Flow<List<Friend>> = flow {
        while (true) {
            emit(loadFriends().map { it.toDomain() })
            delay(POLL_INTERVAL_MS)
        }
    }.flowOn(Dispatchers.IO)

    override suspend fun sendRequest(fromUid: String, toUid: String) {
        backend.sendFriendRequest(toUid)
    }

    override suspend fun respondToRequest(request: FriendRequest, accept: Boolean) {
        if (accept) backend.acceptRequest(request.id) else backend.rejectRequest(request.id)
    }

    private suspend fun loadFriends(): List<BackendFriend> = withContext(Dispatchers.IO) {
        val cached = friendCache
        if (cached != null && System.currentTimeMillis() - friendsLoadedAt < POLL_INTERVAL_MS) return@withContext cached
        synchronized(this@BackendSocialAdapter) {
            val latest = friendCache
            if (latest != null && System.currentTimeMillis() - friendsLoadedAt < POLL_INTERVAL_MS) return@synchronized latest
            null
        } ?: backend.getFriends().also {
            friendCache = it
            friendsLoadedAt = System.currentTimeMillis()
        }
    }

    private companion object {
        const val POLL_INTERVAL_MS = 5_000L
    }
}
