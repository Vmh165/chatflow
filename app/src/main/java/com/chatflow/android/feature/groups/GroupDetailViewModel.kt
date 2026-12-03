package com.chatflow.android.feature.groups

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.chatflow.android.data.backend.BackendFriend
import com.chatflow.android.data.backend.BackendGroupRepository
import com.chatflow.android.data.backend.BackendSocialRepository
import com.chatflow.android.data.backend.BackendSearchUser
import com.chatflow.android.domain.group.GroupChat
import com.chatflow.android.domain.group.GroupMember
import com.chatflow.android.domain.group.GroupRole
import com.chatflow.android.feature.common.toUserFacingMessage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class GroupDetailUiState(
    val group: GroupChat? = null,
    val isLoading: Boolean = false,
    val isActionRunning: Boolean = false,
    val error: String? = null,
    val successNotice: String? = null,
    val friends: List<BackendFriend> = emptyList(),
    val isSearchingUsers: Boolean = false,
    val searchResults: List<BackendSearchUser> = emptyList(),
) {
    fun currentUserMember(currentUserId: String): GroupMember? =
        group?.members?.firstOrNull { it.userId == currentUserId }

    fun currentUserRole(currentUserId: String): GroupRole {
        if (group?.ownerId == currentUserId) return GroupRole.OWNER
        return currentUserMember(currentUserId)?.role ?: GroupRole.MEMBER
    }

    fun canManageMembers(currentUserId: String): Boolean {
        val role = currentUserRole(currentUserId)
        return role == GroupRole.OWNER || role == GroupRole.DEPUTY
    }

    fun canEditGroup(currentUserId: String): Boolean = canManageMembers(currentUserId)

    fun isOwner(currentUserId: String): Boolean = group?.ownerId == currentUserId
}

class GroupDetailViewModel(
    private val groupRepository: BackendGroupRepository,
    private val socialRepository: BackendSocialRepository? = null,
    private val customScope: CoroutineScope? = null,
) : ViewModel() {

    private val scope: CoroutineScope get() = customScope ?: viewModelScope

    private val _uiState = MutableStateFlow(GroupDetailUiState())
    val uiState: StateFlow<GroupDetailUiState> = _uiState.asStateFlow()

    private var currentGroupId: String = ""

    fun loadGroup(groupId: String) {
        if (groupId.isBlank()) return
        currentGroupId = groupId
        _uiState.update { it.copy(isLoading = true, error = null) }
        scope.launch {
            try {
                val group = groupRepository.getGroup(groupId)
                if (group != null) {
                    _uiState.update { it.copy(group = group, isLoading = false, error = null) }
                } else {
                    _uiState.update { it.copy(isLoading = false, error = "Không tìm thấy thông tin nhóm.") }
                }
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        error = e.toUserFacingMessage("Không thể tải thông tin nhóm. Kiểm tra kết nối mạng.")
                    )
                }
            }
        }
    }

    fun refreshGroup() {
        if (currentGroupId.isNotBlank()) {
            loadGroup(currentGroupId)
        }
    }

    fun loadFriends() {
        if (socialRepository == null) return
        scope.launch {
            try {
                val friends = socialRepository.getFriends()
                _uiState.update { it.copy(friends = friends) }
            } catch (_: Exception) {
                // Ignore silent friends refresh error
            }
        }
    }

    fun searchUsers(query: String) {
        if (socialRepository == null || query.isBlank()) {
            _uiState.update { it.copy(searchResults = emptyList(), isSearchingUsers = false) }
            return
        }
        _uiState.update { it.copy(isSearchingUsers = true) }
        scope.launch {
            try {
                val page = socialRepository.searchUsers(query.trim())
                val existingMemberIds = _uiState.value.group?.members?.map { it.userId }?.toSet().orEmpty()
                val filtered = page.users.filter { it.id !in existingMemberIds }
                _uiState.update { it.copy(searchResults = filtered, isSearchingUsers = false) }
            } catch (e: Exception) {
                _uiState.update { it.copy(isSearchingUsers = false) }
            }
        }
    }

    fun clearSearchResults() {
        _uiState.update { it.copy(searchResults = emptyList(), isSearchingUsers = false) }
    }

    fun updateGroupInfo(name: String, description: String, avatarUrl: String? = null) {
        val groupId = currentGroupId.ifBlank { _uiState.value.group?.id.orEmpty() }
        if (groupId.isBlank()) return
        _uiState.update { it.copy(isActionRunning = true, error = null, successNotice = null) }
        scope.launch {
            try {
                val updated = groupRepository.updateGroup(groupId, name.trim(), description.trim(), avatarUrl?.trim())
                _uiState.update {
                    it.copy(
                        group = updated,
                        isActionRunning = false,
                        successNotice = "Cập nhật thông tin nhóm thành công."
                    )
                }
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        isActionRunning = false,
                        error = e.toUserFacingMessage("Không thể cập nhật nhóm. Vui lòng thử lại.")
                    )
                }
            }
        }
    }

    fun updateGroupInfoWithAvatar(
        name: String,
        description: String,
        avatarBytes: ByteArray?,
        fileName: String? = null,
        mediaType: String? = null,
    ) {
        val groupId = currentGroupId.ifBlank { _uiState.value.group?.id.orEmpty() }
        if (groupId.isBlank()) return
        _uiState.update { it.copy(isActionRunning = true, error = null, successNotice = null) }
        scope.launch {
            try {
                var avatarUrl: String? = null
                if (avatarBytes != null && avatarBytes.isNotEmpty()) {
                    avatarUrl = groupRepository.uploadAvatar(
                        avatarBytes,
                        fileName ?: "group_avatar.jpg",
                        mediaType ?: "image/jpeg"
                    )
                }
                val updated = groupRepository.updateGroup(groupId, name.trim(), description.trim(), avatarUrl?.trim())
                _uiState.update {
                    it.copy(
                        group = updated,
                        isActionRunning = false,
                        successNotice = "Cập nhật thông tin nhóm thành công."
                    )
                }
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        isActionRunning = false,
                        error = e.toUserFacingMessage("Không thể cập nhật nhóm. Vui lòng thử lại.")
                    )
                }
            }
        }
    }

    fun addMember(userId: String) {
        val groupId = currentGroupId.ifBlank { _uiState.value.group?.id.orEmpty() }
        if (groupId.isBlank() || userId.isBlank()) return
        _uiState.update { it.copy(isActionRunning = true, error = null, successNotice = null) }
        scope.launch {
            try {
                groupRepository.addMember(groupId, userId)
                // Reload group to get updated members
                val refreshed = groupRepository.getGroup(groupId)
                _uiState.update {
                    it.copy(
                        group = refreshed ?: it.group,
                        isActionRunning = false,
                        successNotice = "Đã thêm thành viên vào nhóm thành công."
                    )
                }
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        isActionRunning = false,
                        error = e.toUserFacingMessage("Không thể thêm thành viên. Vui lòng kiểm tra quyền hạn.")
                    )
                }
            }
        }
    }

    fun removeMember(userId: String) {
        val groupId = currentGroupId.ifBlank { _uiState.value.group?.id.orEmpty() }
        if (groupId.isBlank() || userId.isBlank()) return
        _uiState.update { it.copy(isActionRunning = true, error = null, successNotice = null) }
        scope.launch {
            try {
                groupRepository.removeMember(groupId, userId)
                val currentGroup = _uiState.value.group
                val updatedMembers = currentGroup?.members?.filter { it.userId != userId }.orEmpty()
                _uiState.update {
                    it.copy(
                        group = currentGroup?.copy(members = updatedMembers, memberCount = updatedMembers.size),
                        isActionRunning = false,
                        successNotice = "Đã xóa thành viên khỏi nhóm."
                    )
                }
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        isActionRunning = false,
                        error = e.toUserFacingMessage("Không thể xóa thành viên. Vui lòng thử lại.")
                    )
                }
            }
        }
    }

    fun updateMemberRole(userId: String, newRole: GroupRole) {
        val groupId = currentGroupId.ifBlank { _uiState.value.group?.id.orEmpty() }
        if (groupId.isBlank() || userId.isBlank()) return
        _uiState.update { it.copy(isActionRunning = true, error = null, successNotice = null) }
        scope.launch {
            try {
                groupRepository.updateMemberRole(groupId, userId, newRole)
                val currentGroup = _uiState.value.group
                val updatedMembers = currentGroup?.members?.map {
                    if (it.userId == userId) it.copy(role = newRole) else it
                }.orEmpty()
                _uiState.update {
                    it.copy(
                        group = currentGroup?.copy(members = updatedMembers),
                        isActionRunning = false,
                        successNotice = "Đã cập nhật vai trò thành công."
                    )
                }
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        isActionRunning = false,
                        error = e.toUserFacingMessage("Không thể thay đổi quyền thành viên.")
                    )
                }
            }
        }
    }

    fun transferOwnership(newOwnerId: String) {
        val groupId = currentGroupId.ifBlank { _uiState.value.group?.id.orEmpty() }
        if (groupId.isBlank() || newOwnerId.isBlank()) return
        _uiState.update { it.copy(isActionRunning = true, error = null, successNotice = null) }
        scope.launch {
            try {
                groupRepository.transferOwnership(groupId, newOwnerId)
                val currentGroup = _uiState.value.group
                val updatedMembers = currentGroup?.members?.map {
                    when (it.userId) {
                        newOwnerId -> it.copy(role = GroupRole.OWNER)
                        currentGroup.ownerId -> it.copy(role = GroupRole.MEMBER)
                        else -> it
                    }
                }.orEmpty()
                _uiState.update {
                    it.copy(
                        group = currentGroup?.copy(ownerId = newOwnerId, members = updatedMembers),
                        isActionRunning = false,
                        successNotice = "Đã chuyển quyền Trưởng nhóm thành công."
                    )
                }
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        isActionRunning = false,
                        error = e.toUserFacingMessage("Không thể chuyển quyền Trưởng nhóm.")
                    )
                }
            }
        }
    }

    fun leaveGroup(onSuccess: () -> Unit) {
        val groupId = currentGroupId.ifBlank { _uiState.value.group?.id.orEmpty() }
        if (groupId.isBlank()) return
        _uiState.update { it.copy(isActionRunning = true, error = null) }
        scope.launch {
            try {
                groupRepository.leaveGroup(groupId)
                _uiState.update { it.copy(isActionRunning = false) }
                onSuccess()
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        isActionRunning = false,
                        error = e.toUserFacingMessage("Không thể rời nhóm. Vui lòng thử lại.")
                    )
                }
            }
        }
    }

    fun deleteGroup(onSuccess: () -> Unit) {
        val groupId = currentGroupId.ifBlank { _uiState.value.group?.id.orEmpty() }
        if (groupId.isBlank()) return
        _uiState.update { it.copy(isActionRunning = true, error = null) }
        scope.launch {
            try {
                groupRepository.deleteGroup(groupId)
                _uiState.update { it.copy(isActionRunning = false) }
                onSuccess()
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        isActionRunning = false,
                        error = e.toUserFacingMessage("Không thể giải tán nhóm. Vui lòng kiểm tra quyền hạn.")
                    )
                }
            }
        }
    }

    fun clearNotice() {
        _uiState.update { it.copy(successNotice = null) }
    }

    fun clearError() {
        _uiState.update { it.copy(error = null) }
    }

    companion object {
        fun factory(
            groupRepository: BackendGroupRepository,
            socialRepository: BackendSocialRepository? = null,
        ): ViewModelProvider.Factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                return GroupDetailViewModel(groupRepository, socialRepository) as T
            }
        }
    }
}
