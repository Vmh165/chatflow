package com.chatflow.android.feature.profile

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.chatflow.android.data.backend.BackendProfileRepository
import com.chatflow.android.data.backend.BackendAvatarFile
import com.chatflow.android.data.backend.BackendImageLoader
import com.chatflow.android.data.backend.BackendUserProfile
import com.chatflow.android.feature.backend.toBackendUserMessage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class BackendProfileUiState(
    val profile: BackendUserProfile? = null,
    val loading: Boolean = true,
    val saving: Boolean = false,
    val uploadingAvatar: Boolean = false,
    val avatarUploadVersion: Int = 0,
    val error: String? = null,
    val info: String? = null,
)

class BackendProfileViewModel(
    private val repository: BackendProfileRepository,
    private val parentScopeOverride: CoroutineScope? = null,
) : ViewModel() {
    private var accountJob: Job? = null
    private var accountScope: CoroutineScope? = null
    private val _state = MutableStateFlow(BackendProfileUiState())
    val state = _state.asStateFlow()

    fun start() {
        if (accountJob?.isActive == true) return
        val parent = parentScopeOverride ?: viewModelScope
        val job = SupervisorJob(parent.coroutineContext[Job])
        accountJob = job
        accountScope = CoroutineScope(parent.coroutineContext + job)
        refresh()
    }

    fun refresh() {
        val scope = activeScope() ?: return
        scope.launch {
            _state.value = _state.value.copy(loading = true, error = null, info = null)
            try {
                val profile = repository.getMyProfile()
                _state.value = _state.value.copy(profile = profile, loading = false, error = null)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                _state.value = _state.value.copy(
                    loading = false,
                    error = failure.toBackendUserMessage("Không tải được hồ sơ. Hãy thử lại."),
                )
            }
        }
    }

    fun save(displayName: String, bio: String, phoneNumber: String) {
        val scope = activeScope() ?: return
        if (_state.value.saving || _state.value.uploadingAvatar) return
        val current = _state.value.profile
        val name = displayName.trim()
        if (current == null) {
            _state.value = _state.value.copy(error = "Hãy tải hồ sơ trước khi cập nhật.")
            return
        }
        if (name.isBlank()) {
            _state.value = _state.value.copy(error = "Tên hiển thị không được để trống.")
            return
        }
        val nameChanged = name != current.displayName.orEmpty()
        val bioChanged = bio != current.bio.orEmpty()
        val phoneChanged = phoneNumber != current.phoneNumber.orEmpty()
        if (!nameChanged && !bioChanged && !phoneChanged) {
            _state.value = _state.value.copy(error = null, info = "Hồ sơ không có thay đổi.")
            return
        }

        scope.launch {
            _state.value = _state.value.copy(saving = true, error = null, info = null)
            try {
                val updated = repository.updateMyProfile(
                    displayName = name.takeIf { nameChanged },
                    bio = bio.takeIf { bioChanged },
                    phoneNumber = phoneNumber.takeIf { phoneChanged },
                )
                _state.value = _state.value.copy(
                    profile = updated,
                    saving = false,
                    error = null,
                    info = "Đã lưu hồ sơ trên backend.",
                )
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                _state.value = _state.value.copy(
                    saving = false,
                    error = failure.toBackendUserMessage("Không cập nhật được hồ sơ. Hãy thử lại."),
                )
            }
        }
    }

    fun uploadAvatar(file: BackendAvatarFile) {
        val scope = activeScope() ?: return
        if (_state.value.saving || _state.value.uploadingAvatar) return
        if (_state.value.profile == null) {
            _state.value = _state.value.copy(error = "Hãy tải hồ sơ trước khi tải ảnh lên.")
            return
        }
        scope.launch {
            _state.value = _state.value.copy(uploadingAvatar = true, error = null, info = null)
            try {
                val updated = repository.uploadAvatar(file)
                BackendImageLoader.clearCache()
                _state.value = _state.value.copy(
                    profile = updated,
                    uploadingAvatar = false,
                    avatarUploadVersion = _state.value.avatarUploadVersion + 1,
                    error = null,
                    info = "Đã cập nhật ảnh đại diện trên backend.",
                )
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                _state.value = _state.value.copy(
                    uploadingAvatar = false,
                    error = failure.toBackendUserMessage("Không tải ảnh đại diện lên được. Hãy thử lại."),
                )
            }
        }
    }

    fun setPresence(status: String) {
        val scope = activeScope() ?: return
        scope.launch {
            try {
                repository.updatePresence(status)
                // Refresh profile to reflect updated status
                val profile = repository.getMyProfile()
                _state.value = _state.value.copy(profile = profile, error = null, info = "Đã cập nhật trạng thái.")
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                _state.value = _state.value.copy(
                    error = failure.toBackendUserMessage("Không cập nhật được trạng thái. Hãy thử lại."),
                )
            }
        }
    }

    suspend fun loadAvatar(profile: BackendUserProfile): ByteArray? = repository.loadAvatar(profile)

    fun stop() {
        accountJob?.cancel()
        accountJob = null
        accountScope = null
        _state.value = BackendProfileUiState()
    }

    private fun activeScope(): CoroutineScope? = accountScope?.takeIf { accountJob?.isActive == true }

    override fun onCleared() {
        stop()
        super.onCleared()
    }

    companion object {
        fun factory(repository: BackendProfileRepository) = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T =
                BackendProfileViewModel(repository) as T
        }
    }
}
