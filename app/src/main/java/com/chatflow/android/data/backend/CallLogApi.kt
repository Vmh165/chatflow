package com.chatflow.android.data.backend

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject

interface CallLogApi {
    suspend fun fetchConversationCallLogs(
        conversationId: String,
        limit: Int = 30,
        beforeCursor: String? = null,
    ): JSONObject
}

class BackendCallLogApi internal constructor(
    private val api: BackendApiClient,
) : CallLogApi {
    override suspend fun fetchConversationCallLogs(
        conversationId: String,
        limit: Int,
        beforeCursor: String?,
    ): JSONObject = withContext(Dispatchers.IO) {
        val query = linkedMapOf("limit" to limit.coerceIn(1, 100).toString())
        if (!beforeCursor.isNullOrBlank()) {
            query["before"] = beforeCursor
        }
        api.get("/api/chat/conversations/$conversationId/call-logs", query)
    }
}
