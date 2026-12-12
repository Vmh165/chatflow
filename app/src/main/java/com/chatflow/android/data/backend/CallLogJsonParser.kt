package com.chatflow.android.data.backend

import com.chatflow.android.domain.chat.CallLog
import com.chatflow.android.domain.chat.CallLogPage
import com.chatflow.android.domain.chat.CallLogStatus
import com.chatflow.android.domain.chat.CallLogTimelineMerger
import com.chatflow.android.domain.chat.CallLogType
import com.chatflow.android.domain.chat.CallParticipant
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone

object CallLogJsonParser {
    private val isoFormats = listOf(
        "yyyy-MM-dd'T'HH:mm:ss.SSSXXX",
        "yyyy-MM-dd'T'HH:mm:ssXXX",
        "yyyy-MM-dd'T'HH:mm:ss.SSS'Z'",
        "yyyy-MM-dd'T'HH:mm:ss'Z'",
    )

    fun parsePage(response: JSONObject): CallLogPage {
        val array = response.optJSONArray("callLogs")
            ?: response.optJSONArray("items")
            ?: response.optJSONArray("data")
            ?: JSONArray()

        val parsed = (0 until array.length()).mapNotNull { index ->
            array.optJSONObject(index)?.let(::parseCallLog)
        }
        val deduped = CallLogTimelineMerger.dedupeByCallId(emptyList(), parsed)

        val pagination = response.optJSONObject("pagination")
        val hasMore = pagination?.optBoolean("hasMore", false)
            ?: response.optBoolean("hasMore", false)
        val nextCursor = pagination?.optString("nextCursor")
            ?.takeIf { it.isNotBlank() && it != "null" }
            ?: response.optString("nextCursor").takeIf { it.isNotBlank() && it != "null" }

        return CallLogPage(
            items = deduped,
            hasMore = hasMore,
            nextCursor = nextCursor,
        )
    }

    fun parseSocketPayload(payload: JSONObject, expectedConversationId: String? = null): CallLog? {
        val nested = payload.optJSONObject("callLog") ?: payload.optJSONObject("data")
        val target = nested ?: payload
        val envelopeConvId = payload.optString("conversationId").takeIf { it.isNotBlank() && it != "null" }
        val parsed = parseCallLog(target, fallbackConversationId = envelopeConvId) ?: return null
        if (!expectedConversationId.isNullOrBlank() && parsed.conversationId != expectedConversationId) {
            return null
        }
        return parsed
    }

    fun parseCallLog(json: JSONObject, fallbackConversationId: String? = null): CallLog? {
        val callId = json.optString("callId").takeIf { it.isNotBlank() && it != "null" }
            ?: return null
        val conversationId = json.optString("conversationId").takeIf { it.isNotBlank() && it != "null" }
            ?: fallbackConversationId
            ?: return null
        val id = json.optString("id").takeIf { it.isNotBlank() && it != "null" } ?: callId
        val callerId = json.optString("callerId").takeIf { it.isNotBlank() && it != "null" }.orEmpty()
        val callType = CallLogType.fromRaw(
            json.optString("callType").takeIf { it.isNotBlank() && it != "null" }
                ?: json.optString("type").takeIf { it.isNotBlank() && it != "null" },
        )
        val callStatus = CallLogStatus.fromRaw(
            json.optString("callStatus").takeIf { it.isNotBlank() && it != "null" }
                ?: json.optString("status").takeIf { it.isNotBlank() && it != "null" },
        )

        val participants = parseParticipants(json.opt("participants"), json.optString("calleeId"))
        val startedAt = parseTimestamp(json, "startedAt")
        val answeredAt = parseTimestamp(json, "answeredAt")
        val endedAt = parseTimestamp(json, "endedAt")
        val createdAt = parseTimestamp(json, "createdAt") ?: endedAt ?: startedAt

        val rawDuration = json.optLong("durationSeconds", 0L).coerceAtLeast(0L)
        val durationSeconds = when (callStatus) {
            CallLogStatus.COMPLETED, CallLogStatus.INTERRUPTED -> {
                if (rawDuration > 0L) {
                    rawDuration
                } else if (answeredAt != null && endedAt != null && endedAt >= answeredAt) {
                    (endedAt - answeredAt) / 1000L
                } else {
                    0L
                }
            }
            CallLogStatus.MISSED, CallLogStatus.REJECTED, CallLogStatus.CANCELLED -> 0L
        }

        val endedBy = json.optString("endedBy").takeIf { it.isNotBlank() && it != "null" }

        return CallLog(
            id = id,
            callId = callId,
            conversationId = conversationId,
            callerId = callerId,
            participants = participants,
            callType = callType,
            callStatus = callStatus,
            startedAtEpochMillis = startedAt,
            answeredAtEpochMillis = answeredAt,
            endedAtEpochMillis = endedAt,
            durationSeconds = durationSeconds,
            endedBy = endedBy,
            createdAtEpochMillis = createdAt,
        )
    }

    private fun parseParticipants(raw: Any?, fallbackCalleeId: String?): List<CallParticipant> {
        val result = mutableListOf<CallParticipant>()
        if (raw is JSONArray) {
            for (i in 0 until raw.length()) {
                val item = raw.opt(i)
                when (item) {
                    is JSONObject -> {
                        val userId = item.optString("userId").takeIf { it.isNotBlank() && it != "null" }
                            ?: item.optString("id").takeIf { it.isNotBlank() && it != "null" }
                            ?: continue
                        val displayName = item.optString("displayName").takeIf { it.isNotBlank() && it != "null" }
                            ?: item.optString("username").takeIf { it.isNotBlank() && it != "null" }
                        val avatarUrl = item.optString("avatarUrl").takeIf { it.isNotBlank() && it != "null" }
                        result += CallParticipant(userId = userId, displayName = displayName, avatarUrl = avatarUrl)
                    }
                    is String -> {
                        if (item.isNotBlank() && item != "null") {
                            result += CallParticipant(userId = item)
                        }
                    }
                }
            }
        }
        val callee = fallbackCalleeId?.takeIf { it.isNotBlank() && it != "null" }
        if (callee != null && result.none { it.userId == callee }) {
            result += CallParticipant(userId = callee)
        }
        return result
    }

    private fun parseTimestamp(json: JSONObject, key: String): Long? {
        val raw = json.opt(key) ?: return null
        if (raw == JSONObject.NULL) return null
        if (raw is Number) {
            val v = raw.toLong()
            return if (v > 0L) v else null
        }
        val text = raw.toString().trim()
        if (text.isBlank() || text == "null") return null
        text.toLongOrNull()?.let { num -> return if (num > 0L) num else null }
        for (pattern in isoFormats) {
            val parsed = runCatching {
                SimpleDateFormat(pattern, Locale.US).apply {
                    timeZone = TimeZone.getTimeZone("UTC")
                }.parse(text)?.time
            }.getOrNull()
            if (parsed != null) return parsed
        }
        return null
    }
}
