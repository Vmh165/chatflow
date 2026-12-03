package com.chatflow.android.data.backend

import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone

data class NotificationActor(
    val id: String,
    val username: String? = null,
    val displayName: String? = null,
    val avatarUrl: String? = null,
)

data class BackendNotification(
    val id: String,
    val type: String,
    val title: String,
    val body: String,
    val isRead: Boolean,
    val createdAtEpochMillis: Long?,
    val conversationId: String? = null,
    val actorId: String? = null,
    val actor: NotificationActor? = null,
) {
    val effectiveActorId: String?
        get() = actorId?.takeIf(String::isNotBlank) ?: actor?.id?.takeIf(String::isNotBlank)

    val effectiveActorName: String?
        get() = actor?.displayName?.takeIf(String::isNotBlank)
            ?: actor?.username?.takeIf(String::isNotBlank)

    companion object {
        /**
         * Parses REST or Socket notification payload.
         * Handles both REST (with actor object) and Socket (with actorId or actor).
         */
        fun fromJson(json: JSONObject): BackendNotification? {
            val id = json.optString("id").takeIf(String::isNotBlank) ?: return null
            val type = json.optString("type").ifBlank { "GENERAL" }
            val title = json.optString("title").ifBlank { "Thông báo" }
            val body = json.optString("body").ifBlank {
                json.optString("content").ifBlank {
                    json.optString("message")
                }
            }
            val isRead = json.optBoolean("isRead", json.optBoolean("read", false))
            val createdAt = json.optString("createdAt").toEpochMillis()
                ?: json.optLong("createdAt").takeIf { it > 0 }
            val conversationId = json.optString("conversationId").takeIf { it.isNotBlank() && it != "null" }
            val explicitActorId = json.optString("actorId").takeIf { it.isNotBlank() && it != "null" }

            val actorObj = json.optJSONObject("actor")
            val actor = if (actorObj != null) {
                val aId = actorObj.optString("id").takeIf(String::isNotBlank)
                    ?: explicitActorId
                    ?: ""
                NotificationActor(
                    id = aId,
                    username = actorObj.optString("username").takeIf { it.isNotBlank() && it != "null" },
                    displayName = actorObj.optString("displayName").takeIf { it.isNotBlank() && it != "null" },
                    avatarUrl = actorObj.optString("avatarUrl").takeIf { it.isNotBlank() && it != "null" },
                )
            } else if (!explicitActorId.isNullOrBlank()) {
                NotificationActor(id = explicitActorId)
            } else {
                null
            }

            val finalActorId = explicitActorId ?: actor?.id

            return BackendNotification(
                id = id,
                type = type,
                title = title,
                body = body,
                isRead = isRead,
                createdAtEpochMillis = createdAt,
                conversationId = conversationId,
                actorId = finalActorId,
                actor = actor,
            )
        }

        private fun String?.toEpochMillis(): Long? {
            if (this.isNullOrBlank() || this == "null") return null
            return runCatching {
                java.time.Instant.parse(this).toEpochMilli()
            }.getOrElse {
                runCatching {
                    SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSSXXX", Locale.US).apply {
                        timeZone = TimeZone.getTimeZone("UTC")
                    }.parse(this)?.time ?: SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ssXXX", Locale.US).apply {
                        timeZone = TimeZone.getTimeZone("UTC")
                    }.parse(this)?.time
                }.getOrNull()
            }
        }
    }
}

data class NotificationPage(
    val notifications: List<BackendNotification>,
    val unreadCount: Int,
    val nextCursor: String?,
)
