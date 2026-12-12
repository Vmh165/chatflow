package com.chatflow.android.data.backend

import android.content.Context
import com.chatflow.android.BuildConfig
import io.socket.client.IO
import io.socket.client.Socket
import io.socket.emitter.Emitter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.withContext
import org.json.JSONObject

sealed interface NotificationLiveEvent {
    data class NewNotification(val notification: BackendNotification, val serverUnreadCount: Int?) : NotificationLiveEvent
    data class NotificationRead(val notificationId: String, val serverUnreadCount: Int?) : NotificationLiveEvent
    object Reconnected : NotificationLiveEvent
}

open class BackendNotificationRepository internal constructor(
    private val api: BackendApiClient,
    private val socketProvider: () -> Socket?,
) {
    @Volatile private var socket: Socket? = null

    constructor(context: Context) : this(context.applicationContext, BackendSessionStore(context.applicationContext))

    private constructor(context: Context, sessions: BackendSessionStore) : this(
        BackendApiClient(BuildConfig.CHATFLOW_API_BASE_URL, sessions),
        {
            val token = sessions.accessToken()
            if (token.isNullOrBlank()) null else runCatching {
                IO.socket(
                    BuildConfig.CHATFLOW_API_BASE_URL,
                    IO.Options.builder().setAuth(mapOf("token" to token)).setReconnection(true).build(),
                )
            }.getOrNull()
        },
    )

    /**
     * Contract: GET /api/notifications?limit=...&before=...
     */
    open suspend fun getNotifications(limit: Int = 20, before: String? = null): NotificationPage = withContext(Dispatchers.IO) {
        val query = mutableMapOf("limit" to limit.coerceIn(1, 100).toString())
        if (!before.isNullOrBlank()) query["before"] = before

        val response = api.get("/api/notifications", query)
        val array = response.optJSONArray("notifications")
        val notifications = array?.let { arr ->
            (0 until arr.length()).mapNotNull { idx ->
                arr.optJSONObject(idx)?.let { BackendNotification.fromJson(it) }
            }
        }.orEmpty()

        val rawUnread = if (response.has("unreadCount")) {
            response.optInt("unreadCount")
        } else {
            notifications.count { !it.isRead }
        }
        val unreadCount = maxOf(0, rawUnread)
        val nextCursor = response.optString("nextCursor").takeIf { it.isNotBlank() && it != "null" }
            ?: if (notifications.size >= limit) notifications.lastOrNull()?.id else null

        NotificationPage(
            notifications = notifications,
            unreadCount = unreadCount,
            nextCursor = nextCursor,
        )
    }

    /**
     * Contract: PATCH /api/notifications/:id/read
     * The backend has a /read-all route, but this repository currently exposes only
     * the per-notification operation and does not call that route.
     */
    open suspend fun markAsRead(notificationId: String): Int? = withContext(Dispatchers.IO) {
        require(notificationId.isNotBlank()) { "Notification ID must not be blank." }
        val response = api.patch("/api/notifications/$notificationId/read", JSONObject())
        if (response.has("unreadCount")) maxOf(0, response.optInt("unreadCount")) else null
    }

    /**
     * Observes realtime Socket events:
     * - "notification_new": New notification pushed from backend
     * - "notification_read": Notification marked as read on server
     * - Socket.EVENT_CONNECT: Triggers reconnect re-sync
     */
    open fun observeLiveEvents(): Flow<NotificationLiveEvent> = callbackFlow {
        val activeSock = activeSocket()

        val onNotificationNew = Emitter.Listener { args ->
            val payload = args.firstOrNull() as? JSONObject ?: return@Listener
            val notifObj = payload.optJSONObject("notification") ?: payload
            val notif = BackendNotification.fromJson(notifObj)
            if (notif != null) {
                val serverUnread = if (payload.has("unreadCount")) maxOf(0, payload.optInt("unreadCount")) else null
                trySend(NotificationLiveEvent.NewNotification(notif, serverUnread))
            }
        }

        val onNotificationRead = Emitter.Listener { args ->
            val payload = args.firstOrNull() as? JSONObject ?: return@Listener
            val notifId = payload.optString("id").takeIf(String::isNotBlank)
                ?: payload.optString("notificationId").takeIf(String::isNotBlank)
                ?: return@Listener
            val serverUnread = if (payload.has("unreadCount")) maxOf(0, payload.optInt("unreadCount")) else null
            trySend(NotificationLiveEvent.NotificationRead(notifId, serverUnread))
        }

        val onConnect = Emitter.Listener {
            trySend(NotificationLiveEvent.Reconnected)
        }

        if (activeSock != null) {
            activeSock.on("notification_new", onNotificationNew)
            activeSock.on("notification_read", onNotificationRead)
            activeSock.on(Socket.EVENT_CONNECT, onConnect)
            if (!activeSock.connected()) activeSock.connect()
        }

        awaitClose {
            activeSock?.off("notification_new", onNotificationNew)
            activeSock?.off("notification_read", onNotificationRead)
            activeSock?.off(Socket.EVENT_CONNECT, onConnect)
        }
    }

    @Synchronized
    private fun activeSocket(): Socket? {
        socket?.let { return it }
        return socketProvider()?.also { socket = it }
    }

    open fun close() {
        socket?.disconnect()
        socket?.close()
        socket = null
    }
}
