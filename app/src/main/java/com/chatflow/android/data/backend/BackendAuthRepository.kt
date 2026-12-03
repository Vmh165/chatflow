package com.chatflow.android.data.backend

import android.content.Context
import com.chatflow.android.BuildConfig
import com.chatflow.android.domain.auth.AuthRepository
import com.chatflow.android.domain.auth.AuthSession
import com.chatflow.android.domain.auth.ChatUser
import com.chatflow.android.domain.profile.UserProfile
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.withContext
import kotlinx.coroutines.Dispatchers

class BackendAuthRepository(context: Context) : AuthRepository {
    private val sessions = BackendSessionStore(context.applicationContext)
    private val api = BackendApiClient(BuildConfig.CHATFLOW_API_BASE_URL, sessions)
    private val userState = MutableStateFlow(sessions.read()?.user)
    override val currentUser: Flow<ChatUser?> = userState

    override suspend fun register(displayName: String, email: String, password: String): AuthSession =
        register(displayName.trim().lowercase().replace(Regex("[^a-z0-9_.-]"), "").take(32), displayName, email, password)

    override suspend fun register(username: String, displayName: String, email: String, password: String): AuthSession = withContext(Dispatchers.IO) {
        val result = api.post("/api/auth/register", RegisterRequestDto(username, email, password, displayName).toJson())
        accept(AuthResponseDto.fromJson(result), "Tạo tài khoản backend thành công.")
    }

    override suspend fun signIn(email: String, password: String): AuthSession = withContext(Dispatchers.IO) {
        val result = api.post("/api/auth/login", CredentialsRequestDto(email, password).toJson())
        accept(AuthResponseDto.fromJson(result), "Đăng nhập backend thành công.")
    }

    override suspend fun syncProfile(user: ChatUser): AuthSession = withContext(Dispatchers.IO) {
        try {
            val dto = BackendUserDto.fromJson(api.get("/api/users/me").getJSONObject("user"))
            val refreshed = dto.toDomain()
            userState.value = refreshed
            sessions.read()?.let { sessions.save(it.copy(user = refreshed)) }
            AuthSession(refreshed, profileSynced = true)
        } catch (failure: BackendAuthException) {
            if (failure.httpStatus == 401) signOut()
            AuthSession(user, profileSynced = false, profileSyncMessage = failure.message)
        } catch (_: Exception) {
            AuthSession(user, profileSynced = false, profileSyncMessage = "Không thể xác nhận hồ sơ backend. Kiểm tra kết nối rồi thử lại.")
        }
    }

    override suspend fun getProfile(uid: String): UserProfile? = withContext(Dispatchers.IO) {
        BackendProfileRepository(api).getMyProfile().toUserProfile()
    }

    override suspend fun updateProfile(user: ChatUser, displayName: String, bio: String): UserProfile = withContext(Dispatchers.IO) {
        BackendProfileRepository(api)
            .updateMyProfile(displayName = displayName.trim(), bio = bio)
            .toUserProfile()
    }

    override suspend fun sendPasswordReset(email: String) {
        throw BackendAuthException("NOT_SUPPORTED", 501, "Đặt lại mật khẩu backend chưa được triển khai.")
    }

    override fun signOut() {
        sessions.clear()
        userState.value = null
    }

    private fun accept(response: AuthResponseDto, message: String): AuthSession {
        val user = response.user.toDomain()
        sessions.save(StoredBackendSession(user, response.token, System.currentTimeMillis() + response.expiresInSeconds * 1000))
        userState.value = user
        return AuthSession(user, profileSynced = true, profileSyncMessage = message)
    }
}
