package com.chatflow.android.feature.chat

import com.chatflow.android.domain.chat.ChatMessage
import com.chatflow.android.domain.chat.Conversation
import com.chatflow.android.domain.social.PublicProfile
import java.util.Calendar

internal typealias ConversationRow = Pair<Conversation, PublicProfile?>

internal fun sortConversationsByActivity(items: List<ConversationRow>): List<ConversationRow> =
    items.sortedByDescending { (conversation, _) -> conversation.updatedAtEpochMillis ?: conversation.createdAtEpochMillis ?: Long.MIN_VALUE }

internal fun matchesConversationSearch(row: ConversationRow, query: String): Boolean {
    val normalized = query.trim()
    if (normalized.isEmpty()) return true
    val (conversation, peer) = row
    return conversation.name?.contains(normalized, ignoreCase = true) == true ||
        peer?.displayName?.contains(normalized, ignoreCase = true) == true ||
        peer?.username?.contains(normalized.removePrefix("@"), ignoreCase = true) == true ||
        conversation.lastMessage.contains(normalized, ignoreCase = true)
}

internal fun isNewMessageDay(messages: List<ChatMessage>, index: Int): Boolean {
    if (index !in messages.indices) return false
    if (index == 0) return true
    val previous = messages[index - 1].createdAtEpochMillis ?: return false
    val current = messages[index].createdAtEpochMillis ?: return false
    val previousDay = Calendar.getInstance().apply { timeInMillis = previous }
    val currentDay = Calendar.getInstance().apply { timeInMillis = current }
    return previousDay.get(Calendar.YEAR) != currentDay.get(Calendar.YEAR) ||
        previousDay.get(Calendar.DAY_OF_YEAR) != currentDay.get(Calendar.DAY_OF_YEAR)
}

internal fun isLastInMessageGroup(messages: List<ChatMessage>, index: Int): Boolean {
    if (index !in messages.indices) return false
    if (index == messages.lastIndex) return true
    val current = messages[index]
    val next = messages[index + 1]
    if (current.senderId != next.senderId) return true
    val currentTime = current.createdAtEpochMillis ?: return true
    val nextTime = next.createdAtEpochMillis ?: return true
    val a = Calendar.getInstance().apply { timeInMillis = currentTime }
    val b = Calendar.getInstance().apply { timeInMillis = nextTime }
    return a.get(Calendar.YEAR) != b.get(Calendar.YEAR) || a.get(Calendar.DAY_OF_YEAR) != b.get(Calendar.DAY_OF_YEAR)
}
