package com.chatflow.android.data.backend

import com.chatflow.android.domain.auth.AuthProvider
import com.chatflow.android.domain.auth.ChatUser
import com.chatflow.android.domain.profile.UserProfile
import com.chatflow.android.domain.social.Friend
import com.chatflow.android.domain.social.FriendRequest
import com.chatflow.android.domain.social.PublicProfile
import org.json.JSONArray
import org.json.JSONObject
import java.text.ParsePosition
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone

data class BackendUserProfile(
    val id: String,
    val username: String?,
    val email: String?,
    val displayName: String?,
    val avatarUrl: String?,
    val bio: String?,
    val phoneNumber: String?,
    val status: String?,
    val createdAtEpochMillis: Long?,
    val updatedAtEpochMillis: Long?,
) {
    fun toChatUser() = ChatUser(
        uid = id,
        email = email.orEmpty(),
        displayName = displayName.orEmpty(),
        provider = AuthProvider.BACKEND,
    )

    fun toUserProfile() = UserProfile(
        uid = id,
        displayName = displayName.orEmpty(),
        email = email.orEmpty(),
        bio = bio.orEmpty(),
        createdAtEpochMillis = createdAtEpochMillis,
    )

    fun toPublicProfile(): PublicProfile? = publicProfileOrNull(id, username, displayName, avatarUrl)
}

data class BackendUserSearchPage(
    val users: List<BackendSearchUser>,
    val nextCursor: String?,
)

data class BackendSearchUser(
    val id: String,
    val username: String?,
    val displayName: String?,
    val avatarUrl: String?,
    val status: String?,
) {
    fun toPublicProfile(): PublicProfile? = publicProfileOrNull(id, username, displayName, avatarUrl)
}

data class BackendFriendRequest(
    val id: String,
    val senderId: String,
    val receiverId: String,
    val status: String,
    val createdAtEpochMillis: Long?,
    val updatedAtEpochMillis: Long?,
    val senderUsername: String? = null,
    val senderDisplayName: String? = null,
    val senderAvatarUrl: String? = null,
    val receiverUsername: String? = null,
    val receiverDisplayName: String? = null,
    val receiverAvatarUrl: String? = null,
) {
    val senderName: String
        get() = senderDisplayName?.takeIf(String::isNotBlank)
            ?: senderUsername?.takeIf(String::isNotBlank)
            ?: "Người dùng ChatFlow"

    val receiverName: String
        get() = receiverDisplayName?.takeIf(String::isNotBlank)
            ?: receiverUsername?.takeIf(String::isNotBlank)
            ?: "Người dùng ChatFlow"

    fun toDomain() = FriendRequest(
        id = id,
        senderId = senderId,
        recipientId = receiverId,
        status = status,
        createdAtEpochMillis = createdAtEpochMillis,
    )
}

data class BackendFriend(
    val id: String,
    val username: String?,
    val displayName: String?,
    val avatarUrl: String?,
    val status: String?,
    val lastSeenAtEpochMillis: Long?,
) {
    fun toDomain() = Friend(uid = id, sinceEpochMillis = null)

    fun toPublicProfile(): PublicProfile? = publicProfileOrNull(id, username, displayName, avatarUrl)
}

data class BackendActionResult(val message: String?)

data class BackendSendRequestResult(
    val message: String?,
    val request: BackendFriendRequest?,
)

internal data class BackendProfileDto(
    val id: String?,
    val username: String?,
    val email: String?,
    val displayName: String?,
    val avatarUrl: String?,
    val bio: String?,
    val phoneNumber: String?,
    val status: String?,
    val createdAt: String?,
    val updatedAt: String?,
) {
    fun toDomain(): BackendUserProfile? = id?.let {
        BackendUserProfile(
            id = it,
            username = username,
            email = email,
            displayName = displayName,
            avatarUrl = avatarUrl,
            bio = bio,
            phoneNumber = phoneNumber,
            status = status,
            createdAtEpochMillis = parseIsoTimestamp(createdAt),
            updatedAtEpochMillis = parseIsoTimestamp(updatedAt),
        )
    }

    companion object {
        fun fromJson(json: JSONObject) = BackendProfileDto(
            id = json.stringOrNull("id"),
            username = json.stringOrNull("username"),
            email = json.stringOrNull("email"),
            displayName = json.stringOrNull("displayName"),
            avatarUrl = json.stringOrNull("avatarUrl"),
            bio = json.stringOrNullPreservingEmpty("bio"),
            phoneNumber = json.stringOrNullPreservingEmpty("phoneNumber"),
            status = json.stringOrNull("status"),
            createdAt = json.stringOrNull("createdAt"),
            updatedAt = json.stringOrNull("updatedAt"),
        )
    }
}

internal data class BackendProfilePatchDto(
    val displayName: String? = null,
    val bio: String? = null,
    val phoneNumber: String? = null,
) {
    fun toJson(): JSONObject {
        require(displayName != null || bio != null || phoneNumber != null) { "At least one supported profile field is required." }
        return JSONObject().apply {
            displayName?.let { put("displayName", it) }
            bio?.let { put("bio", it) }
            phoneNumber?.let { put("phoneNumber", it) }
        }
    }
}

internal data class BackendSearchUserDto(
    val id: String?,
    val username: String?,
    val displayName: String?,
    val avatarUrl: String?,
    val status: String?,
) {
    fun toDomainOrNull(): BackendSearchUser? = id?.let { BackendSearchUser(it, username, displayName, avatarUrl, status) }

    companion object {
        fun fromJson(json: JSONObject) = BackendSearchUserDto(
            id = json.stringOrNull("id"),
            username = json.stringOrNull("username"),
            displayName = json.stringOrNull("displayName"),
            avatarUrl = json.stringOrNull("avatarUrl"),
            status = json.stringOrNull("status"),
        )
    }
}

internal data class BackendUserSearchResponseDto(
    val users: List<BackendSearchUser>,
    val nextCursor: String?,
) {
    companion object {
        fun fromJson(json: JSONObject): BackendUserSearchResponseDto {
            val array = json.requiredArrayOrNull("users")
            return BackendUserSearchResponseDto(
                users = array?.objects()?.mapNotNull(BackendSearchUserDto::fromJson)?.mapNotNull(BackendSearchUserDto::toDomainOrNull).orEmpty(),
                nextCursor = json.stringOrNull("nextCursor"),
            )
        }
    }
}

internal data class BackendFriendRequestDto(
    val id: String?,
    val senderId: String?,
    val receiverId: String?,
    val status: String?,
    val createdAt: String?,
    val updatedAt: String?,
    val senderUsername: String? = null,
    val senderDisplayName: String? = null,
    val senderAvatarUrl: String? = null,
    val receiverUsername: String? = null,
    val receiverDisplayName: String? = null,
    val receiverAvatarUrl: String? = null,
) {
    fun toDomainOrNull(): BackendFriendRequest? {
        val requestId = id ?: return null
        val sender = senderId ?: return null
        val receiver = receiverId ?: return null
        val safeStatus = status?.trim()?.takeIf(String::isNotEmpty)?.lowercase(Locale.ROOT) ?: "unknown"
        return BackendFriendRequest(
            id = requestId,
            senderId = sender,
            receiverId = receiver,
            status = safeStatus,
            createdAtEpochMillis = parseIsoTimestamp(createdAt),
            updatedAtEpochMillis = parseIsoTimestamp(updatedAt),
            senderUsername = senderUsername,
            senderDisplayName = senderDisplayName,
            senderAvatarUrl = senderAvatarUrl,
            receiverUsername = receiverUsername,
            receiverDisplayName = receiverDisplayName,
            receiverAvatarUrl = receiverAvatarUrl,
        )
    }

    companion object {
        fun fromJson(json: JSONObject): BackendFriendRequestDto {
            val senderObj = json.objectOrNull("sender") ?: json.objectOrNull("user")
            val receiverObj = json.objectOrNull("receiver")
            val senderId = json.stringOrNull("senderId") ?: senderObj?.stringOrNull("id")
            val receiverId = json.stringOrNull("receiverId") ?: receiverObj?.stringOrNull("id")

            return BackendFriendRequestDto(
                id = json.stringOrNull("id"),
                senderId = senderId,
                receiverId = receiverId,
                status = json.stringOrNull("status"),
                createdAt = json.stringOrNull("createdAt"),
                updatedAt = json.stringOrNull("updatedAt"),
                senderUsername = senderObj?.stringOrNull("username"),
                senderDisplayName = senderObj?.stringOrNull("displayName"),
                senderAvatarUrl = senderObj?.stringOrNull("avatarUrl"),
                receiverUsername = receiverObj?.stringOrNull("username"),
                receiverDisplayName = receiverObj?.stringOrNull("displayName"),
                receiverAvatarUrl = receiverObj?.stringOrNull("avatarUrl"),
            )
        }
    }
}

internal data class BackendFriendRequestListDto(val requests: List<BackendFriendRequest>) {
    companion object {
        fun fromJson(json: JSONObject): BackendFriendRequestListDto {
            val array = json.requiredArrayOrNull("requests")
            return BackendFriendRequestListDto(
                array?.objects()?.mapNotNull(BackendFriendRequestDto::fromJson)?.mapNotNull(BackendFriendRequestDto::toDomainOrNull).orEmpty(),
            )
        }
    }
}

internal data class BackendFriendDto(
    val id: String?,
    val username: String?,
    val displayName: String?,
    val avatarUrl: String?,
    val status: String?,
    val lastSeenAt: String?,
) {
    fun toDomainOrNull(): BackendFriend? = id?.let {
        BackendFriend(it, username, displayName, avatarUrl, status, parseIsoTimestamp(lastSeenAt))
    }

    companion object {
        fun fromJson(json: JSONObject) = BackendFriendDto(
            id = json.stringOrNull("id"),
            username = json.stringOrNull("username"),
            displayName = json.stringOrNull("displayName"),
            avatarUrl = json.stringOrNull("avatarUrl"),
            status = json.stringOrNull("status"),
            lastSeenAt = json.stringOrNull("lastSeenAt"),
        )
    }
}

internal data class BackendFriendListDto(val friends: List<BackendFriend>) {
    companion object {
        fun fromJson(json: JSONObject): BackendFriendListDto {
            val array = json.requiredArrayOrNull("friends")
            return BackendFriendListDto(
                array?.objects()?.mapNotNull(BackendFriendDto::fromJson)?.mapNotNull(BackendFriendDto::toDomainOrNull).orEmpty(),
            )
        }
    }
}

internal data class BackendActionResponseDto(val message: String?) {
    companion object {
        fun fromJson(json: JSONObject) = BackendActionResponseDto(json.stringOrNull("message"))
    }
}

internal data class BackendSendRequestResponseDto(
    val message: String?,
    val request: BackendFriendRequest?,
) {
    companion object {
        fun fromJson(json: JSONObject): BackendSendRequestResponseDto {
            val requestObject = json.objectOrNull("request")
            return BackendSendRequestResponseDto(
                message = json.stringOrNull("message"),
                request = requestObject?.let(BackendFriendRequestDto::fromJson)?.toDomainOrNull(),
            )
        }
    }
}

private fun publicProfileOrNull(id: String, username: String?, displayName: String?, avatarUrl: String? = null): PublicProfile? {
    val safeUsername = username ?: return null
    val safeDisplayName = displayName ?: return null
    return PublicProfile(uid = id, username = safeUsername, displayName = safeDisplayName, avatarUrl = avatarUrl)
}

private fun JSONObject.stringOrNull(key: String): String? {
    if (!has(key) || isNull(key)) return null
    return (opt(key) as? String)?.takeIf(String::isNotBlank)
}

private fun JSONObject.stringOrNullPreservingEmpty(key: String): String? {
    if (!has(key) || isNull(key)) return null
    return opt(key) as? String
}

private fun JSONObject.objectOrNull(key: String): JSONObject? =
    if (!has(key) || isNull(key)) null else opt(key) as? JSONObject

private fun JSONObject.requiredArrayOrNull(key: String): JSONArray? {
    if (!has(key)) throw BackendContractException("Backend response is missing '$key'.")
    if (isNull(key)) return null
    return opt(key) as? JSONArray ?: throw BackendContractException("Backend field '$key' must be an array or null.")
}

private fun JSONArray.objects(): List<JSONObject> = buildList {
    for (index in 0 until length()) (opt(index) as? JSONObject)?.let(::add)
}

private fun parseIsoTimestamp(value: String?): Long? {
    if (value.isNullOrBlank()) return null
    val patterns = listOf("yyyy-MM-dd'T'HH:mm:ss.SSSXXX", "yyyy-MM-dd'T'HH:mm:ssXXX")
    for (pattern in patterns) {
        val format = SimpleDateFormat(pattern, Locale.US).apply {
            isLenient = false
            timeZone = TimeZone.getTimeZone("UTC")
        }
        val position = ParsePosition(0)
        val parsed = format.parse(value, position)
        if (parsed != null && position.index == value.length) return parsed.time
    }
    return null
}
