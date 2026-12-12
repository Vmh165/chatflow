package com.chatflow.android.domain.chat

import kotlinx.coroutines.flow.Flow

data class CallLogPage(
    val items: List<CallLog>,
    val hasMore: Boolean,
    val nextCursor: String? = null,
)

sealed interface CallLogSyncEvent {
    data class Upserted(val callLog: CallLog) : CallLogSyncEvent
}

interface CallLogRepository {
    /**
     * Explicit gate indicating whether the backend REST endpoint
     * `GET /api/chat/conversations/:conversationId/call-logs` is active.
     * Kept `false` until the backend deploys the endpoint so Android does not fire failing 404 calls.
     */
    val isBackendEndpointEnabled: Boolean

    suspend fun getCallLogs(
        conversationId: String,
        limit: Int = 30,
        beforeCursor: String? = null,
    ): CallLogPage

    fun observeCallLogEvents(conversationId: String): Flow<CallLogSyncEvent>
}

object CallLogTimelineMerger {
    /**
     * Deduplicate [CallLog] items by [CallLog.callId], keeping the latest record
     * (preferring non-zero duration / newer [CallLog.timelineTimestampMillis] / updated fields).
     */
    fun dedupeByCallId(existing: List<CallLog>, incoming: List<CallLog>): List<CallLog> {
        val byCallId = LinkedHashMap<String, CallLog>(existing.size + incoming.size)
        for (item in existing) {
            byCallId[item.callId] = item
        }
        for (item in incoming) {
            val prev = byCallId[item.callId]
            byCallId[item.callId] = if (prev == null) item else pickPreferred(prev, item)
        }
        return byCallId.values.sortedWith(
            compareBy<CallLog>({ it.timelineTimestampMillis }, { it.callId }),
        )
    }

    /**
     * Merge regular [ChatMessage] list and [CallLog] list into a single chronologically ordered timeline,
     * deduplicating any `CALL_LOG` system messages by `callId` and regular messages by `id`.
     */
    fun mergeIntoTimeline(
        messages: List<ChatMessage>,
        callLogs: List<CallLog>,
    ): List<ChatMessage> {
        val regularById = LinkedHashMap<String, ChatMessage>(messages.size)
        val embeddedCallLogs = mutableListOf<CallLog>()

        for (msg in messages) {
            val embedded = msg.callLog
            if (msg.messageType == MessageType.CALL_LOG && embedded != null) {
                embeddedCallLogs += embedded
            } else {
                regularById[msg.id] = msg
            }
        }

        val mergedCallLogs = dedupeByCallId(embeddedCallLogs, callLogs)
        val combined = ArrayList<ChatMessage>(regularById.size + mergedCallLogs.size)
        combined.addAll(regularById.values)
        for (log in mergedCallLogs) {
            combined += log.toSystemChatMessage()
        }

        return combined.sortedWith(
            compareBy<ChatMessage>(
                { it.createdAtEpochMillis ?: Long.MAX_VALUE },
                { it.id },
            ),
        )
    }

    private fun pickPreferred(prev: CallLog, next: CallLog): CallLog {
        // Prefer the incoming update when it is newer or has finalized end/duration info
        return if (
            next.timelineTimestampMillis >= prev.timelineTimestampMillis ||
            next.endedAtEpochMillis != null && prev.endedAtEpochMillis == null ||
            next.durationSeconds > prev.durationSeconds
        ) {
            next
        } else {
            prev
        }
    }
}
