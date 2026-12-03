package com.chatflow.android.data.backend

import com.chatflow.android.domain.auth.AuthProvider
import com.chatflow.android.domain.auth.ChatUser
import org.json.JSONObject

internal data class CredentialsRequestDto(val login: String, val password: String) {
    fun toJson() = JSONObject().put("login", login).put("password", password)
}

internal data class RegisterRequestDto(
    val username: String,
    val email: String,
    val password: String,
    val displayName: String,
) {
    fun toJson() = JSONObject()
        .put("username", username)
        .put("email", email)
        .put("password", password)
        .put("displayName", displayName)
}

internal data class BackendUserDto(
    val id: String,
    val username: String,
    val email: String,
    val displayName: String,
    val avatarUrl: String?,
) {
    fun toDomain() = ChatUser(uid = id, email = email, displayName = displayName, provider = AuthProvider.BACKEND)

    companion object {
        fun fromJson(json: JSONObject) = BackendUserDto(
            id = json.getString("id"),
            username = json.optString("username"),
            email = json.optString("email"),
            displayName = json.optString("displayName").ifBlank { json.optString("username") },
            avatarUrl = json.optString("avatarUrl").takeIf { it.isNotBlank() && it != "null" },
        )
    }
}

internal data class AuthResponseDto(val user: BackendUserDto, val token: String, val expiresInSeconds: Long) {
    companion object {
        fun fromJson(json: JSONObject): AuthResponseDto {
            val token = json.optString("token").takeIf { it.isNotBlank() && it != "null" }
                ?: throw BackendContractException("Backend auth response is missing a valid token.")
            val expiresIn = json.optLong("expiresIn", 0L)
            if (expiresIn <= 0L) throw BackendContractException("Backend auth response is missing a valid expiresIn value.")
            val user = json.opt("user") as? JSONObject
                ?: throw BackendContractException("Backend auth response is missing a user object.")
            val userId = user.optString("id").takeIf { it.isNotBlank() && it != "null" }
                ?: throw BackendContractException("Backend auth response is missing a user id.")
            return AuthResponseDto(BackendUserDto.fromJson(user), token, expiresIn).also {
                if (it.user.id != userId) throw BackendContractException("Backend auth response contains an invalid user id.")
            }
        }
    }
}
