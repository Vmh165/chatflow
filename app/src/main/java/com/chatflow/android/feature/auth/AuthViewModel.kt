package com.chatflow.android.feature.auth

import android.util.Log
import com.chatflow.android.feature.common.toUserFacingMessage

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.chatflow.android.domain.auth.AuthFieldErrors
import com.chatflow.android.domain.auth.AuthFormValidator
import com.chatflow.android.domain.auth.AuthRepository
import com.chatflow.android.domain.auth.ChatUser
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class AuthUiState(
    val username: String = "",
    val displayName: String = "",
    val email: String = "",
    val password: String = "",
    val isRegistration: Boolean = false,
    val isLoading: Boolean = false,
    val profileSyncLoading: Boolean = false,
    val currentUser: ChatUser? = null,
    val profileSynced: Boolean? = null,
    val profileName: String = "",
    val profileBio: String = "",
    val profileCreatedAtEpochMillis: Long? = null,
    val profileLoading: Boolean = false,
    val profileSaving: Boolean = false,
    val fieldErrors: AuthFieldErrors = AuthFieldErrors(),
    val errorMessage: String? = null,
    val infoMessage: String? = null,
)

internal fun AuthUiState.clearAuthenticatedAccount(): AuthUiState = copy(
    currentUser = null,
    profileSynced = null,
    profileSyncLoading = false,
    profileName = "",
    profileBio = "",
    profileCreatedAtEpochMillis = null,
    profileLoading = false,
    profileSaving = false,
    errorMessage = null,
    infoMessage = null,
    fieldErrors = AuthFieldErrors(),
)

internal fun AuthUiState.withAuthenticatedAccount(
    user: ChatUser,
    shouldSyncProfile: Boolean,
): AuthUiState {
    val changedUser = currentUser?.uid != user.uid
    return copy(
        currentUser = user,
        profileSynced = if (changedUser) null else profileSynced,
        profileSyncLoading = shouldSyncProfile,
        profileName = if (changedUser) user.displayName else profileName,
        profileBio = if (changedUser) "" else profileBio,
        profileCreatedAtEpochMillis = if (changedUser) null else profileCreatedAtEpochMillis,
        profileLoading = if (changedUser) false else profileLoading,
        profileSaving = if (changedUser) false else profileSaving,
        errorMessage = if (changedUser) null else errorMessage,
        fieldErrors = if (changedUser) AuthFieldErrors() else fieldErrors,
        infoMessage = if (shouldSyncProfile) "Đang kiểm tra hồ sơ..." else infoMessage,
    )
}

class AuthViewModel(
    private val repository: AuthRepository,
) : ViewModel() {
    private val _uiState = MutableStateFlow(AuthUiState())
    val uiState = _uiState.asStateFlow()
    private var accountUid: String? = null
    private var accountJob = SupervisorJob(viewModelScope.coroutineContext[Job])
    private var accountScope = CoroutineScope(viewModelScope.coroutineContext + accountJob)

    private fun switchAccountScope(uid: String?) {
        if (accountUid == uid) return
        accountJob.cancel()
        accountUid = uid
        accountJob = SupervisorJob(viewModelScope.coroutineContext[Job])
        accountScope = CoroutineScope(viewModelScope.coroutineContext + accountJob)
    }

    init {
        viewModelScope.launch {
            repository.currentUser.collect { user ->
                switchAccountScope(user?.uid)
                val previousState = _uiState.value
                if (previousState.currentUser?.uid != user?.uid) {
                    Log.i("ChatFlow", "auth_viewmodel_state_observed state=${if (user == null) "signed_out" else "signed_in"} accountChanged=${previousState.currentUser != null && user != null} loading=${previousState.isLoading}")
                }
                if (user == null) {
                    _uiState.update { it.clearAuthenticatedAccount() }
                } else {
                    val changedUser = previousState.currentUser?.uid != user.uid
                    val shouldSyncProfile = changedUser && !previousState.isLoading
                    _uiState.update {
                        it.withAuthenticatedAccount(user, shouldSyncProfile)
                    }
                    if (shouldSyncProfile) {
                        accountScope.launch {
                            val session = repository.syncProfile(user)
                            _uiState.update { state ->
                                if (state.currentUser?.uid == user.uid) {
                                    state.copy(
                                        currentUser = session.user,
                                        profileSynced = session.profileSynced,
                                        profileSyncLoading = false,
                                        infoMessage = session.profileSyncMessage,
                                    )
                                } else state
                            }
                        }
                    }
                }
            }
        }
    }

    fun onDisplayNameChanged(value: String) = updateForm { copy(displayName = value) }
    fun onUsernameChanged(value: String) = updateForm { copy(username = value) }
    fun onEmailChanged(value: String) = updateForm { copy(email = value) }
    fun onPasswordChanged(value: String) = updateForm { copy(password = value) }
    fun onProfileNameChanged(value: String) = _uiState.update { it.copy(profileName = value, errorMessage = null) }
    fun onProfileBioChanged(value: String) = _uiState.update { it.copy(profileBio = value, errorMessage = null) }

    fun loadProfile() {
        val user = _uiState.value.currentUser ?: return
        accountScope.launch {
            _uiState.update { it.copy(profileLoading = true, errorMessage = null) }
            try {
                val profile = repository.getProfile(user.uid)
                _uiState.update { state ->
                    if (state.currentUser?.uid == user.uid) state.copy(
                        profileName = profile?.displayName ?: user.displayName,
                        profileBio = profile?.bio.orEmpty(),
                        profileCreatedAtEpochMillis = profile?.createdAtEpochMillis,
                        profileLoading = false,
                    ) else state
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                _uiState.update { it.copy(profileLoading = false, errorMessage = error.toUserFacingMessage("Không tải được hồ sơ. Kiểm tra Firestore Rules và kết nối mạng.")) }
            }
        }
    }

    fun saveProfile() {
        val state = _uiState.value
        val user = state.currentUser ?: return
        val name = state.profileName.trim()
        val bio = state.profileBio.trim()
        if (name.isBlank() || name.length > 80 || bio.length > 160) {
            _uiState.update { it.copy(errorMessage = "Tên hiển thị cần từ 1–80 ký tự; giới thiệu tối đa 160 ký tự.") }
            return
        }
        accountScope.launch {
            _uiState.update { it.copy(profileSaving = true, errorMessage = null, infoMessage = null) }
            try {
                val profile = repository.updateProfile(user, name, bio)
                _uiState.update { current ->
                    if (current.currentUser?.uid == user.uid) current.copy(
                        profileSaving = false,
                        profileName = profile.displayName,
                        profileBio = profile.bio,
                        currentUser = user.copy(displayName = profile.displayName),
                        infoMessage = "Đã lưu hồ sơ lên Firestore.",
                    ) else current
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                _uiState.update { it.copy(profileSaving = false, errorMessage = error.toUserFacingMessage("Không lưu được hồ sơ. Hãy kiểm tra Firestore Rules và thử lại.")) }
            }
        }
    }

    fun setRegistrationMode(isRegistration: Boolean) {
        _uiState.update {
            it.copy(
                isRegistration = isRegistration,
                errorMessage = null,
                infoMessage = null,
                fieldErrors = AuthFieldErrors(),
            )
        }
    }

    fun submit() {
        val form = _uiState.value
        Log.i("ChatFlow", "auth_submit_requested mode=${if (form.isRegistration) "register" else "sign_in"} alreadySignedIn=${form.currentUser != null}")
        val errors = AuthFormValidator.validate(
            displayName = form.displayName,
            email = form.email,
            password = form.password,
            isRegistration = form.isRegistration,
            username = form.username,
        )
        if (!errors.isValid) {
            _uiState.update { it.copy(fieldErrors = errors, errorMessage = null, infoMessage = null) }
            return
        }

        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, fieldErrors = AuthFieldErrors(), errorMessage = null, infoMessage = null) }
            try {
                val session = if (form.isRegistration) {
                    repository.register(form.username.trim(), form.displayName.trim(), form.email.trim(), form.password)
                } else {
                    repository.signIn(form.email.trim(), form.password)
                }
                switchAccountScope(session.user.uid)
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        profileSyncLoading = false,
                        password = "",
                        currentUser = session.user,
                        profileSynced = session.profileSynced,
                        infoMessage = session.profileSyncMessage,
                        profileName = session.user.displayName,
                        profileBio = "",
                        profileCreatedAtEpochMillis = null,
                        profileLoading = false,
                        profileSaving = false,
                    )
                }
                Log.i("ChatFlow", "auth_submit_succeeded profileSynced=${session.profileSynced}")
                loadProfile()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                val safeCode = (error as? com.chatflow.android.data.backend.BackendAuthException)?.code ?: "OTHER"
                Log.e("ChatFlow", "auth_submit_failed type=${error.javaClass.simpleName} code=$safeCode")
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        password = "",
                        errorMessage = error.toUserFacingMessage("Đã xảy ra lỗi. Hãy thử lại."),
                    )
                }
            }
        }
    }

    fun sendPasswordReset() {
        val form = _uiState.value
        val emailError = AuthFormValidator.validateEmail(form.email)
        if (emailError != null) {
            _uiState.update { it.copy(fieldErrors = it.fieldErrors.copy(email = emailError), errorMessage = null) }
            return
        }

        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, errorMessage = null, infoMessage = null) }
            try {
                repository.sendPasswordReset(form.email.trim())
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        infoMessage = "Nếu email này đã đăng ký, hướng dẫn đặt lại mật khẩu sẽ được gửi.",
                    )
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                _uiState.update {
                    it.copy(isLoading = false, errorMessage = error.toUserFacingMessage("Không gửi được email đặt lại mật khẩu."))
                }
            }
        }
    }

    fun signOut() {
        val before = _uiState.value
        Log.i("ChatFlow", "auth_viewmodel_signout_started uiSignedIn=${before.currentUser != null} loading=${before.isLoading} profileSyncLoading=${before.profileSyncLoading}")
        switchAccountScope(null)
        repository.signOut()
        _uiState.update {
            it.clearAuthenticatedAccount().copy(password = "")
        }
        Log.i("ChatFlow", "auth_viewmodel_signout_published uiSignedIn=${_uiState.value.currentUser != null} loading=${_uiState.value.isLoading}")
    }

    private fun updateForm(transform: AuthUiState.() -> AuthUiState) {
        _uiState.update { it.transform().copy(errorMessage = null, infoMessage = null, fieldErrors = AuthFieldErrors()) }
    }

    companion object {
        fun factory(repository: AuthRepository): ViewModelProvider.Factory =
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T {
                    if (!modelClass.isAssignableFrom(AuthViewModel::class.java)) {
                        throw IllegalArgumentException("Unknown ViewModel class: ${modelClass.name}")
                    }
                    return AuthViewModel(repository) as T
                }
            }
    }
}
