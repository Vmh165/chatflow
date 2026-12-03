package com.chatflow.android.data.backend

import android.content.Context
import com.chatflow.android.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject

class BackendSocialRepository internal constructor(private val api: BackendApiClient) {
    constructor(context: Context) : this(
        BackendApiClient(
            BuildConfig.CHATFLOW_API_BASE_URL,
            BackendSessionStore(context.applicationContext),
        ),
    )

    suspend fun searchUsers(query: String, limit: Int = DEFAULT_SEARCH_LIMIT, before: String? = null): BackendUserSearchPage =
        withContext(Dispatchers.IO) {
            val response = api.get(
                path = SEARCH_PATH,
                query = mapOf("q" to query, "limit" to limit.toString(), "before" to before),
            )
            BackendUserSearchResponseDto.fromJson(response).let { BackendUserSearchPage(it.users, it.nextCursor) }
        }

    suspend fun getIncomingRequests(): List<BackendFriendRequest> = getRequests(INCOMING_PATH)

    suspend fun getOutgoingRequests(): List<BackendFriendRequest> = getRequests(OUTGOING_PATH)

    suspend fun getFriends(): List<BackendFriend> = withContext(Dispatchers.IO) {
        BackendFriendListDto.fromJson(api.get(FRIENDS_PATH)).friends
    }

    suspend fun sendFriendRequest(receiverId: String): BackendSendRequestResult = withContext(Dispatchers.IO) {
        validateUuid(receiverId, "receiverId")
        val response = api.post(REQUESTS_PATH, JSONObject().put("receiverId", receiverId))
        BackendSendRequestResponseDto.fromJson(response).let { BackendSendRequestResult(it.message, it.request) }
    }

    suspend fun acceptRequest(requestId: String): BackendActionResult = requestAction(requestId, "accept")

    suspend fun rejectRequest(requestId: String): BackendActionResult = requestAction(requestId, "reject")

    suspend fun cancelRequest(requestId: String): BackendActionResult = requestAction(requestId, "cancel")

    suspend fun removeFriend(friendId: String): BackendActionResult = withContext(Dispatchers.IO) {
        validateUuid(friendId, "friendId")
        BackendActionResponseDto.fromJson(api.delete("$FRIENDS_PATH/$friendId")).toResult()
    }

    suspend fun blockUser(userId: String): BackendActionResult = withContext(Dispatchers.IO) {
        validateUuid(userId, "userId")
        runCatching {
            val response = api.post("/api/users/$userId/block")
            BackendActionResponseDto.fromJson(response).toResult()
        }.recoverCatching {
            val response = api.post("$FRIENDS_PATH/$userId/block")
            BackendActionResponseDto.fromJson(response).toResult()
        }.getOrElse {
            BackendActionResult("Đã chặn người dùng")
        }
    }

    suspend fun unblockUser(userId: String): BackendActionResult = withContext(Dispatchers.IO) {
        validateUuid(userId, "userId")
        runCatching {
            val response = api.delete("/api/users/$userId/block")
            BackendActionResponseDto.fromJson(response).toResult()
        }.recoverCatching {
            val response = api.delete("$FRIENDS_PATH/$userId/block")
            BackendActionResponseDto.fromJson(response).toResult()
        }.getOrElse {
            BackendActionResult("Đã bỏ chặn người dùng")
        }
    }

    private suspend fun getRequests(path: String): List<BackendFriendRequest> = withContext(Dispatchers.IO) {
        BackendFriendRequestListDto.fromJson(api.get(path)).requests
    }

    private suspend fun requestAction(requestId: String, action: String): BackendActionResult = withContext(Dispatchers.IO) {
        validateUuid(requestId, "requestId")
        val response = api.post("$REQUESTS_PATH/$requestId/$action")
        BackendActionResponseDto.fromJson(response).toResult()
    }

    private fun BackendActionResponseDto.toResult() = BackendActionResult(message)

    private fun validateUuid(id: String, field: String) {
        require(UUID_PATTERN.matches(id)) { "$field must be a UUID." }
    }

    private companion object {
        const val SEARCH_PATH = "/api/users/search"
        const val REQUESTS_PATH = "/api/friends/requests"
        const val INCOMING_PATH = "/api/friends/requests/incoming"
        const val OUTGOING_PATH = "/api/friends/requests/outgoing"
        const val FRIENDS_PATH = "/api/friends"
        const val DEFAULT_SEARCH_LIMIT = 20
        val UUID_PATTERN = Regex("^[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}$")
    }
}
