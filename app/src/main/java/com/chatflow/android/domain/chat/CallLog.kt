package com.chatflow.android.domain.chat

enum class CallLogType {
    AUDIO,
    VIDEO,
    ;

    companion object {
        fun fromRaw(raw: String?): CallLogType = when (raw?.trim()?.uppercase()) {
            "VIDEO" -> VIDEO
            else -> AUDIO
        }
    }
}

enum class CallLogStatus {
    COMPLETED,
    MISSED,
    REJECTED,
    CANCELLED,
    INTERRUPTED,
    ;

    companion object {
        fun fromRaw(raw: String?): CallLogStatus = when (raw?.trim()?.uppercase()) {
            "COMPLETED", "ANSWERED", "ENDED" -> COMPLETED
            "MISSED", "TIMEOUT", "NO_ANSWER" -> MISSED
            "REJECTED", "DECLINED", "BUSY" -> REJECTED
            "CANCELLED", "CANCELED" -> CANCELLED
            "INTERRUPTED", "DROPPED", "DISCONNECTED", "FAILED" -> INTERRUPTED
            else -> INTERRUPTED
        }
    }
}

data class CallParticipant(
    val userId: String,
    val displayName: String? = null,
    val avatarUrl: String? = null,
)

data class CallLog(
    val id: String,
    val callId: String,
    val conversationId: String,
    val callerId: String,
    val participants: List<CallParticipant> = emptyList(),
    val callType: CallLogType,
    val callStatus: CallLogStatus,
    val startedAtEpochMillis: Long? = null,
    val answeredAtEpochMillis: Long? = null,
    val endedAtEpochMillis: Long? = null,
    val durationSeconds: Long = 0L,
    val endedBy: String? = null,
    val createdAtEpochMillis: Long? = null,
) {
    /** Effective chronological timestamp used to place this call log in the chat timeline. */
    val timelineTimestampMillis: Long
        get() = createdAtEpochMillis ?: endedAtEpochMillis ?: startedAtEpochMillis ?: 0L

    /** Stable deterministic message ID keyed by [callId] to guarantee idempotent timeline merging. */
    val systemMessageId: String
        get() = "call_log_$callId"

    fun toSystemChatMessage(): ChatMessage = ChatMessage(
        id = systemMessageId,
        senderId = callerId,
        text = CallLogFormatter.summaryText(this),
        createdAtEpochMillis = timelineTimestampMillis.takeIf { it > 0L },
        status = callStatus.name,
        messageType = MessageType.CALL_LOG,
        callLog = this,
    )
}

object CallLogFormatter {
    fun titleText(callLog: CallLog): String = when (callLog.callStatus) {
        CallLogStatus.COMPLETED -> if (callLog.callType == CallLogType.VIDEO) {
            "Cuộc gọi video"
        } else {
            "Cuộc gọi thoại"
        }
        CallLogStatus.MISSED -> if (callLog.callType == CallLogType.VIDEO) {
            "Cuộc gọi video nhỡ"
        } else {
            "Cuộc gọi thoại nhỡ"
        }
        CallLogStatus.REJECTED -> "Cuộc gọi bị từ chối"
        CallLogStatus.CANCELLED -> "Cuộc gọi đã bị hủy"
        CallLogStatus.INTERRUPTED -> "Cuộc gọi đã kết thúc"
    }

    fun formatDuration(durationSeconds: Long): String {
        val safe = durationSeconds.coerceAtLeast(0L)
        val hours = safe / 3600L
        val minutes = (safe % 3600L) / 60L
        val seconds = safe % 60L
        return when {
            hours > 0L && minutes > 0L -> "$hours giờ $minutes phút"
            hours > 0L -> "$hours giờ"
            minutes > 0L && seconds > 0L -> "$minutes phút $seconds giây"
            minutes > 0L -> "$minutes phút"
            else -> "$seconds giây"
        }
    }

    fun subtitleText(callLog: CallLog, currentUserId: String? = null, isGroup: Boolean = false): String? {
        val parts = mutableListOf<String>()

        when (callLog.callStatus) {
            CallLogStatus.COMPLETED -> {
                parts += formatDuration(callLog.durationSeconds)
            }
            CallLogStatus.INTERRUPTED -> {
                if (callLog.durationSeconds > 0L) {
                    parts += formatDuration(callLog.durationSeconds)
                }
            }
            CallLogStatus.REJECTED -> {
                val typeLabel = if (callLog.callType == CallLogType.VIDEO) "Cuộc gọi video" else "Cuộc gọi thoại"
                val roleNote = when {
                    currentUserId.isNullOrBlank() -> null
                    callLog.endedBy == currentUserId -> "Bạn đã từ chối"
                    callLog.callerId == currentUserId -> "Người nhận đã từ chối"
                    else -> null
                }
                parts += listOfNotNull(typeLabel, roleNote).joinToString(" • ")
            }
            CallLogStatus.CANCELLED -> {
                val typeLabel = if (callLog.callType == CallLogType.VIDEO) "Cuộc gọi video" else "Cuộc gọi thoại"
                val roleNote = when {
                    currentUserId.isNullOrBlank() -> null
                    callLog.callerId == currentUserId -> "Bạn đã hủy"
                    else -> "Người gọi đã hủy"
                }
                parts += listOfNotNull(typeLabel, roleNote).joinToString(" • ")
            }
            CallLogStatus.MISSED -> {
                if (isGroup) {
                    val callerName = callLog.participants
                        .firstOrNull { it.userId == callLog.callerId }
                        ?.displayName
                        ?.takeIf { it.isNotBlank() }
                    if (callerName != null) {
                        parts += "Từ $callerName"
                    }
                }
            }
        }

        return parts.joinToString(" • ").takeIf { it.isNotBlank() }
    }

    fun summaryText(callLog: CallLog): String {
        val title = titleText(callLog)
        val sub = subtitleText(callLog)
        return if (sub != null) "$title • $sub" else title
    }
}
