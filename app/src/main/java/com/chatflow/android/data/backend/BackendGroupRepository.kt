package com.chatflow.android.data.backend

import android.content.Context
import com.chatflow.android.BuildConfig
import com.chatflow.android.domain.group.GroupChat
import com.chatflow.android.domain.group.GroupMember
import com.chatflow.android.domain.group.GroupRole
import com.chatflow.android.domain.group.GroupJoinRequest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone

class BackendGroupRepository internal constructor(private val api: BackendApiClient) {
    constructor(context: Context) : this(
        BackendApiClient(
            BuildConfig.CHATFLOW_API_BASE_URL,
            BackendSessionStore(context.applicationContext),
        ),
    )

    suspend fun getGroups(): List<GroupChat> = withContext(Dispatchers.IO) {
        // Backend contract: Backend does NOT have GET /api/chat/groups (returns 404).
        // Groups are returned as conversations with type "GROUP" in GET /api/chat/conversations.
        try {
            val response = api.get("/api/chat/conversations", mapOf("limit" to "100"))
            val array = response.optJSONArray("conversations")
                ?: response.optJSONArray("data")
                ?: response.optJSONArray("groups")
            array?.let { arr ->
                (0 until arr.length()).mapNotNull { index ->
                    val obj = arr.optJSONObject(index) ?: return@mapNotNull null
                    val type = obj.optString("type")
                    val isGroup = type.equals("GROUP", ignoreCase = true) || obj.optBoolean("isGroup", false)
                    if (isGroup) obj.toGroupChat() else null
                }
            }.orEmpty()
        } catch (e: Exception) {
            emptyList()
        }
    }

    suspend fun createGroup(name: String, description: String, memberIds: List<String>): GroupChat = withContext(Dispatchers.IO) {
        val payload = JSONObject()
            .put("name", name.trim())
            .put("description", description.trim())
            .put("memberIds", JSONArray(memberIds))
        // Contract: POST /api/chat/groups
        val response = api.post("/api/chat/groups", payload)
        val groupObj = response.optJSONObject("group")
            ?: response.optJSONObject("conversation")
            ?: response
        groupObj.toGroupChat()
    }

    suspend fun getGroup(groupId: String): GroupChat? = withContext(Dispatchers.IO) {
        if (groupId.isBlank()) return@withContext null
        // 1. Try dedicated group endpoint if supported
        val direct = runCatching {
            val response = api.get("/api/chat/groups/$groupId")
            val obj = response.optJSONObject("group") ?: response.optJSONObject("conversation") ?: response
            obj.toGroupChat().takeIf { it.id.isNotBlank() }
        }.getOrNull()
        if (direct != null) return@withContext direct

        // 2. Try conversation endpoint
        val convDirect = runCatching {
            val response = api.get("/api/chat/conversations/$groupId")
            val obj = response.optJSONObject("conversation") ?: response
            obj.toGroupChat().takeIf { it.id.isNotBlank() }
        }.getOrNull()
        if (convDirect != null) return@withContext convDirect

        // 3. Fallback: find from conversations list
        getGroups().firstOrNull { it.id == groupId }
    }

    suspend fun uploadAvatar(bytes: ByteArray, fileName: String, mediaType: String): String = withContext(Dispatchers.IO) {
        val uploadRes = api.postMultipart("/api/chat/attachments", "file", fileName, mediaType, bytes)
        val url = uploadRes.optJSONObject("attachment")?.optString("url")
            ?: uploadRes.optString("url")
        if (url.isBlank()) throw IllegalStateException("Không nhận được URL ảnh sau khi tải lên.")
        url
    }

    suspend fun updateGroup(groupId: String, name: String?, description: String?, avatarUrl: String? = null): GroupChat = withContext(Dispatchers.IO) {
        val payload = JSONObject()
        if (!name.isNullOrBlank()) payload.put("name", name.trim())
        if (!description.isNullOrBlank()) payload.put("description", description.trim())
        if (!avatarUrl.isNullOrBlank()) payload.put("avatarUrl", avatarUrl.trim())
        val response = api.patch("/api/chat/groups/$groupId", payload)
        val groupObj = response.optJSONObject("group") ?: response
        groupObj.toGroupChat()
    }

    suspend fun addMember(groupId: String, userId: String): Unit = withContext(Dispatchers.IO) {
        val payload = JSONObject().put("userId", userId)
        api.post("/api/chat/groups/$groupId/members", payload)
    }

    suspend fun removeMember(groupId: String, userId: String): Unit = withContext(Dispatchers.IO) {
        api.delete("/api/chat/groups/$groupId/members/$userId")
    }

    suspend fun updateMemberRole(groupId: String, userId: String, role: GroupRole): Unit = withContext(Dispatchers.IO) {
        // Luôn gửi role OWNER, DEPUTY hoặc MEMBER lên backend
        val payload = JSONObject().put("role", role.name)
        api.patch("/api/chat/groups/$groupId/members/$userId/role", payload)
    }

    suspend fun transferOwnership(groupId: String, newOwnerId: String): Unit = withContext(Dispatchers.IO) {
        val payload = JSONObject().put("newOwnerId", newOwnerId)
        api.post("/api/chat/groups/$groupId/transfer-ownership", payload)
    }

    suspend fun leaveGroup(groupId: String): Unit = withContext(Dispatchers.IO) {
        api.post("/api/chat/groups/$groupId/leave")
    }

    suspend fun deleteGroup(groupId: String): Unit = withContext(Dispatchers.IO) {
        api.delete("/api/chat/groups/$groupId")
    }

    suspend fun getJoinRequests(groupId: String): List<GroupJoinRequest> = withContext(Dispatchers.IO) {
        val response = runCatching { api.get("/api/chat/groups/$groupId/requests") }.getOrNull() ?: return@withContext emptyList()
        val array = response.optJSONArray("requests") ?: return@withContext emptyList()
        (0 until array.length()).mapNotNull { index ->
            val obj = array.optJSONObject(index) ?: return@mapNotNull null
            val user = obj.optJSONObject("user")
            GroupJoinRequest(
                requestId = obj.optString("id"),
                userId = obj.optString("userId").ifBlank { user?.optString("id").orEmpty() },
                username = user?.optString("username").orEmpty(),
                displayName = user?.optString("displayName").orEmpty(),
                status = obj.optString("status", "PENDING"),
            )
        }
    }

    suspend fun reviewJoinRequest(groupId: String, requestId: String, accept: Boolean): Unit = withContext(Dispatchers.IO) {
        val action = if (accept) "accept" else "reject"
        // Contract: POST /api/chat/groups/:id/requests/:requestId/accept hoặc /reject
        api.post("/api/chat/groups/$groupId/requests/$requestId/$action")
    }

    private fun JSONObject.toGroupChat(): GroupChat {
        val convObj = optJSONObject("conversation")
        val groupObj = optJSONObject("group")
        val target = groupObj ?: convObj ?: this

        val id = target.optString("id").takeIf(String::isNotBlank)
            ?: target.optString("groupId").takeIf(String::isNotBlank)
            ?: target.optString("conversationId").takeIf(String::isNotBlank)
            ?: optString("conversationId").takeIf(String::isNotBlank)
            ?: optString("groupId").takeIf(String::isNotBlank)
            ?: optString("id").takeIf(String::isNotBlank)
            ?: convObj?.optString("id").orEmpty()

        val name = target.optString("name").takeIf(String::isNotBlank)
            ?: target.optString("title").takeIf(String::isNotBlank)
            ?: optString("name").takeIf(String::isNotBlank)
            ?: optString("title").takeIf(String::isNotBlank)
            ?: convObj?.optString("name").takeIf { !it.isNullOrBlank() }
            ?: "Nhóm trò chuyện"

        val description = target.optString("description").takeIf(String::isNotBlank)
            ?: optString("description")

        val ownerObj = target.optJSONObject("owner") ?: target.optJSONObject("creator")
        val ownerId = target.optString("ownerId").takeIf(String::isNotBlank)
            ?: ownerObj?.optString("id")?.takeIf(String::isNotBlank)
            ?: optString("ownerId").takeIf(String::isNotBlank)
            ?: ownerObj?.optString("id").orEmpty()
        val ownerName = ownerObj?.optString("displayName")?.takeIf(String::isNotBlank)
            ?: ownerObj?.optString("username")?.takeIf(String::isNotBlank)

        val avatarUrl = target.optString("avatarUrl").takeIf { it.isNotBlank() && it != "null" }
            ?: target.optString("avatar").takeIf { it.isNotBlank() && it != "null" }
            ?: optString("avatarUrl").takeIf { it.isNotBlank() && it != "null" }

        val membersArray = target.optJSONArray("members") ?: optJSONArray("members")
        val membersList = membersArray?.let { arr ->
            (0 until arr.length()).mapNotNull { idx ->
                val mObj = arr.optJSONObject(idx) ?: return@mapNotNull null
                val userObj = mObj.optJSONObject("user") ?: mObj
                val roleStr = mObj.optString("role")
                val memberAvatar = userObj.optString("avatarUrl").takeIf { it.isNotBlank() && it != "null" }
                    ?: mObj.optString("avatarUrl").takeIf { it.isNotBlank() && it != "null" }
                val memberStatus = userObj.optString("status").ifBlank { mObj.optString("status") }
                val isOnline = memberStatus.equals("ONLINE", ignoreCase = true)
                GroupMember(
                    userId = userObj.optString("id").ifBlank { mObj.optString("userId") },
                    username = userObj.optString("username"),
                    displayName = userObj.optString("displayName").ifBlank { userObj.optString("username") },
                    avatarUrl = memberAvatar,
                    role = GroupRole.fromString(roleStr),
                    isOnline = isOnline,
                )
            }
        }.orEmpty()

        val lastMsg = target.optJSONObject("lastMessage")?.optString("content")
            ?: target.optJSONArray("messages")?.optJSONObject(0)?.optString("content")
            ?: optJSONObject("lastMessage")?.optString("content")
            ?: optJSONArray("messages")?.optJSONObject(0)?.optString("content").orEmpty()

        return GroupChat(
            id = id,
            name = name,
            description = description,
            ownerId = ownerId,
            members = membersList,
            memberCount = if (membersList.isNotEmpty()) membersList.size else target.optInt("memberCount", optInt("memberCount", 1)),
            lastMessage = lastMsg,
            createdAtEpochMillis = target.optString("createdAt").toEpochMillis() ?: optString("createdAt").toEpochMillis(),
            avatarUrl = avatarUrl,
            ownerName = ownerName,
        )
    }

    private fun String?.toEpochMillis(): Long? {
        if (this.isNullOrBlank() || this == "null") return null
        return runCatching {
            SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSSXXX", Locale.US).apply {
                timeZone = TimeZone.getTimeZone("UTC")
                isLenient = false
            }.parse(this)?.time
        }.getOrNull()
    }
}
