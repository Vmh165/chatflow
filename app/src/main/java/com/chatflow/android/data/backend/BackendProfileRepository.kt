package com.chatflow.android.data.backend

import android.content.Context
import com.chatflow.android.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.util.Locale

data class BackendAvatarFile(
    val fileName: String,
    val mediaType: String,
    val bytes: ByteArray,
)

class BackendProfileRepository internal constructor(private val api: BackendApiClient) {
    constructor(context: Context) : this(
        BackendApiClient(
            BuildConfig.CHATFLOW_API_BASE_URL,
            BackendSessionStore(context.applicationContext),
        ),
    )

    suspend fun getMyProfile(): BackendUserProfile = withContext(Dispatchers.IO) {
        val user = api.get(ME_PATH).requiredObject("user")
        BackendProfileDto.fromJson(user).toDomain()
            ?: throw BackendContractException("Backend user response is missing a valid id.")
    }

    suspend fun updateMyProfile(
        displayName: String? = null,
        bio: String? = null,
        phoneNumber: String? = null,
    ): BackendUserProfile = withContext(Dispatchers.IO) {
        val patch = BackendProfilePatchDto(displayName = displayName, bio = bio, phoneNumber = phoneNumber).toJson()
        api.patch(ME_PATH, patch)
        getMyProfile()
    }

    suspend fun uploadAvatar(file: BackendAvatarFile): BackendUserProfile = withContext(Dispatchers.IO) {
        val mediaType = normalizeAvatarMediaType(file.mediaType)
        require(file.bytes.isNotEmpty()) { "Avatar image is empty." }
        require(file.bytes.size <= MAX_AVATAR_BYTES) { "Avatar image must be 5 MiB or smaller." }
        val rawName = file.fileName.substringAfterLast('/').substringAfterLast('\\').takeIf(String::isNotBlank)
            ?: "avatar"
        val ext = when (mediaType) {
            "image/png" -> ".png"
            "image/gif" -> ".gif"
            "image/webp" -> ".webp"
            else -> ".jpg"
        }
        val fileName = if (rawName.contains('.')) rawName else "$rawName$ext"
        api.patchMultipart(AVATAR_PATH, "file", fileName, mediaType, file.bytes)
        getMyProfile()
    }

    /**
     * Contract: PATCH /api/users/me/status
     * Body: { "status": "ONLINE" | "BUSY" | "OFFLINE" }
     */
    suspend fun updatePresence(status: String): Unit = withContext(Dispatchers.IO) {
        val normalized = status.uppercase(Locale.ROOT)
        require(normalized in VALID_STATUSES) { "Invalid presence status: $status" }
        api.patch("/api/users/me/status", JSONObject().put("status", normalized))
    }

    suspend fun loadAvatar(profile: BackendUserProfile): ByteArray? = withContext(Dispatchers.IO) {
        val avatarUrl = profile.avatarUrl ?: return@withContext null
        val response = api.getBytesFromSameOriginUrl(avatarUrl, listOf("api", "users", profile.id, "avatar"))
        if (response.bytes.isNotEmpty() && response.bytes.size <= MAX_AVATAR_BYTES) {
            response.bytes
        } else null
    }

    suspend fun loadAvatarBytesByUrl(avatarUrl: String): ByteArray? = withContext(Dispatchers.IO) {
        if (avatarUrl.isBlank()) return@withContext null
        runCatching {
            val response = api.getBytesFromSameOriginUrl(avatarUrl, emptyList())
            if (response.bytes.isNotEmpty() && response.bytes.size <= MAX_AVATAR_BYTES) {
                response.bytes
            } else null
        }.getOrNull()
    }

    private fun normalizeAvatarMediaType(value: String): String {
        val normalized = value.substringBefore(';').trim().lowercase(Locale.ROOT).let {
            if (it == "image/jpg") "image/jpeg" else it
        }
        require(normalized in SUPPORTED_AVATAR_TYPES) { "Avatar must be JPEG, PNG, GIF, or WebP." }
        return normalized
    }

    private companion object {
        const val ME_PATH = "/api/users/me"
        const val AVATAR_PATH = "/api/users/me/avatar"
        const val MAX_AVATAR_BYTES = 5 * 1024 * 1024
        val SUPPORTED_AVATAR_TYPES = setOf("image/jpeg", "image/png", "image/gif", "image/webp")
        val VALID_STATUSES = setOf("ONLINE", "BUSY", "OFFLINE")
    }
}

private fun JSONObject.requiredObject(key: String) = when {
    !has(key) || isNull(key) -> throw BackendContractException("Backend response is missing '$key'.")
    opt(key) is JSONObject -> getJSONObject(key)
    else -> throw BackendContractException("Backend field '$key' must be an object.")
}
