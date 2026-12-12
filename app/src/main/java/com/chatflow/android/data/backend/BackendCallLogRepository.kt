package com.chatflow.android.data.backend

import android.content.Context
import com.chatflow.android.BuildConfig
import com.chatflow.android.domain.chat.CallLogPage
import com.chatflow.android.domain.chat.CallLogRepository
import com.chatflow.android.domain.chat.CallLogSyncEvent
import io.socket.client.Socket
import io.socket.emitter.Emitter
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import org.json.JSONObject

object CallLogSocketEvents {
    const val ON_CALL_LOG_CREATED = "call_log_created"
    const val ON_CALL_LOG_UPDATED = "call_log_updated"
}

class BackendCallLogRepository internal constructor(
    private val callLogApi: CallLogApi,
    private val socketProvider: () -> Socket?,
    override val isBackendEndpointEnabled: Boolean = false,
) : CallLogRepository {

    constructor(
        context: Context,
        sharedSocketProvider: () -> Socket?,
        isBackendEndpointEnabled: Boolean = false,
    ) : this(
        callLogApi = BackendCallLogApi(
            BackendApiClient(
                BuildConfig.CHATFLOW_API_BASE_URL,
                BackendSessionStore(context.applicationContext),
            ),
        ),
        socketProvider = sharedSocketProvider,
        isBackendEndpointEnabled = isBackendEndpointEnabled,
    )

    override suspend fun getCallLogs(
        conversationId: String,
        limit: Int,
        beforeCursor: String?,
    ): CallLogPage {
        // Do NOT call an unimplemented REST endpoint until backend enables GET /api/chat/conversations/:id/call-logs
        if (!isBackendEndpointEnabled) {
            return CallLogPage(items = emptyList(), hasMore = false, nextCursor = null)
        }
        val response = callLogApi.fetchConversationCallLogs(
            conversationId = conversationId,
            limit = limit,
            beforeCursor = beforeCursor,
        )
        return CallLogJsonParser.parsePage(response)
    }

    override fun observeCallLogEvents(conversationId: String): Flow<CallLogSyncEvent> = callbackFlow {
        val socket = socketProvider()
        val events = listOf(
            CallLogSocketEvents.ON_CALL_LOG_CREATED,
            CallLogSocketEvents.ON_CALL_LOG_UPDATED,
        )
        val listener = Emitter.Listener { args ->
            val payload = args.firstOrNull() as? JSONObject ?: return@Listener
            val parsed = CallLogJsonParser.parseSocketPayload(
                payload = payload,
                expectedConversationId = conversationId,
            ) ?: return@Listener
            trySend(CallLogSyncEvent.Upserted(parsed))
        }

        if (socket != null) {
            // Register once per collection and remove in awaitClose to prevent duplicate listeners
            events.forEach { event -> socket.on(event, listener) }
            if (!socket.connected()) {
                socket.connect()
            }
        }

        awaitClose {
            events.forEach { event -> socket?.off(event, listener) }
        }
    }
}
