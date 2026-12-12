package com.chatflow.android.domain.group

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GroupChatModelTest {

    @Test
    fun groupRoleHierarchyAndPermissions() {
        val owner = GroupMember(
            userId = "user_owner",
            username = "alice",
            displayName = "Alice Owner",
            role = GroupRole.OWNER
        )
        val deputy = GroupMember(
            userId = "user_deputy",
            username = "bob",
            displayName = "Bob Deputy",
            role = GroupRole.DEPUTY
        )
        val regular = GroupMember(
            userId = "user_member",
            username = "charlie",
            displayName = "Charlie Member",
            role = GroupRole.MEMBER
        )

        val group = GroupChat(
            id = "group_123",
            name = "Test Group",
            description = "Group description",
            ownerId = "user_owner",
            ownerName = "Alice Owner",
            members = listOf(owner, deputy, regular)
        )

        // isOwner
        assertTrue(group.isOwner("user_owner"))
        assertFalse(group.isOwner("user_deputy"))
        assertFalse(group.isOwner("user_member"))
        assertFalse(group.isOwner("outsider"))

        // canManage
        assertTrue(group.canManage("user_owner"))
        assertTrue(group.canManage("user_deputy"))
        assertFalse(group.canManage("user_member"))
        assertFalse(group.canManage("outsider"))

        // effective owner name
        assertEquals("Alice Owner", group.getEffectiveOwnerName())
    }

    @Test
    fun fallbackOwnerNameFromMembersList() {
        val owner = GroupMember(
            userId = "user_owner",
            username = "alice",
            displayName = "Found In Members",
            role = GroupRole.OWNER
        )
        val group = GroupChat(
            id = "group_123",
            name = "Fallback Owner Test",
            description = "Fallback description",
            ownerId = "user_owner",
            ownerName = null,
            members = listOf(owner)
        )

        assertEquals("Found In Members", group.getEffectiveOwnerName())
    }
}
