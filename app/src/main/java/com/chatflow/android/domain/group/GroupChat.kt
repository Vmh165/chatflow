package com.chatflow.android.domain.group

import java.util.Locale

enum class GroupRole {
    OWNER,
    DEPUTY,
    MEMBER;

    companion object {
        fun fromString(value: String?): GroupRole = when (value?.trim()?.uppercase(Locale.ROOT)) {
            "OWNER" -> OWNER
            "DEPUTY", "ADMIN" -> DEPUTY // Ánh xạ Admin sang DEPUTY theo quy định Backend
            else -> MEMBER
        }
    }

    val displayLabel: String
        get() = when (this) {
            OWNER -> "Trưởng nhóm"
            DEPUTY -> "Phó nhóm"
            MEMBER -> "Thành viên"
        }
}

data class GroupMember(
    val userId: String,
    val username: String,
    val displayName: String,
    val avatarUrl: String? = null,
    val role: GroupRole = GroupRole.MEMBER,
    val isOnline: Boolean = false,
)

data class GroupChat(
    val id: String,
    val name: String,
    val description: String,
    val ownerId: String,
    val members: List<GroupMember> = emptyList(),
    val memberCount: Int = members.size,
    val lastMessage: String = "",
    val createdAtEpochMillis: Long? = null,
    val avatarUrl: String? = null,
    val ownerName: String? = null,
) {
    fun canManage(userId: String): Boolean {
        if (userId == ownerId) return true
        val role = members.firstOrNull { it.userId == userId }?.role
        return role == GroupRole.OWNER || role == GroupRole.DEPUTY
    }

    fun isOwner(userId: String): Boolean = userId == ownerId

    fun getEffectiveOwnerName(): String {
        if (!ownerName.isNullOrBlank()) return ownerName
        val ownerMember = members.firstOrNull { it.userId == ownerId }
        return ownerMember?.displayName?.ifBlank { ownerMember.username } ?: "Trưởng nhóm"
    }
}

data class GroupJoinRequest(
    val requestId: String,
    val userId: String,
    val username: String,
    val displayName: String,
    val status: String = "PENDING",
)
