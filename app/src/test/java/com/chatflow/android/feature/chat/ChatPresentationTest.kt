package com.chatflow.android.feature.chat

import com.chatflow.android.domain.chat.ChatMessage
import com.chatflow.android.domain.chat.Conversation
import com.chatflow.android.domain.social.PublicProfile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ChatPresentationTest {
    @Test fun sortsConversationsByLatestActivity() {
        val old = Conversation("old", emptyList(), 1L, 20L)
        val recent = Conversation("recent", emptyList(), 2L, 30L)
        assertEquals(listOf("recent", "old"), sortConversationsByActivity(listOf(old to null, recent to null)).map { it.first.id })
    }

    @Test fun filtersByPeerNameUsernameAndLastMessage() {
        val row = Conversation("c", emptyList(), 1L, 2L, lastMessage = "See you soon") to PublicProfile("u", "hanh_user", "Hạnh")
        assertTrue(matchesConversationSearch(row, "hạnh"))
        assertTrue(matchesConversationSearch(row, "@HANH"))
        assertTrue(matchesConversationSearch(row, "soon"))
        assertFalse(matchesConversationSearch(row, "unknown"))
    }

    @Test fun filtersByGroupNameForGroupConversations() {
        val groupRow = Conversation(
            id = "g_123",
            memberIds = listOf("u1", "u2"),
            createdAtEpochMillis = 100L,
            updatedAtEpochMillis = 200L,
            lastMessage = "Họp lúc 9h",
            name = "Nhóm Kỹ Thuật",
            isGroup = true,
        ) to null
        assertTrue(matchesConversationSearch(groupRow, "Kỹ Thuật"))
        assertTrue(matchesConversationSearch(groupRow, "kỹ"))
        assertTrue(matchesConversationSearch(groupRow, "Họp"))
        assertFalse(matchesConversationSearch(groupRow, "Nonexistent"))
    }

    @Test fun groupsConsecutiveMessagesAndSeparatesDifferentSenders() {
        val messages = listOf(
            ChatMessage("1", "a", "Hi", 1_798_761_600_000),
            ChatMessage("2", "a", "How are you?", 1_798_761_660_000),
            ChatMessage("3", "b", "Good", 1_798_761_720_000),
        )
        assertFalse(isLastInMessageGroup(messages, 0))
        assertTrue(isLastInMessageGroup(messages, 1))
        assertTrue(isLastInMessageGroup(messages, 2))
    }
}
