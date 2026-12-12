package com.chatflow.android.feature.chat

import com.chatflow.android.data.backend.BackendApiClient
import com.chatflow.android.data.backend.BackendCallLogApi
import com.chatflow.android.data.backend.BackendCallLogRepository
import com.chatflow.android.data.backend.BackendConversationRepository
import com.chatflow.android.data.backend.CallLogJsonParser
import com.chatflow.android.data.backend.CallLogSocketEvents
import com.chatflow.android.domain.auth.ChatUser
import com.chatflow.android.domain.chat.CallLog
import com.chatflow.android.domain.chat.CallLogFormatter
import com.chatflow.android.domain.chat.CallLogPage
import com.chatflow.android.domain.chat.CallLogRepository
import com.chatflow.android.domain.chat.CallLogStatus
import com.chatflow.android.domain.chat.CallLogSyncEvent
import com.chatflow.android.domain.chat.CallLogTimelineMerger
import com.chatflow.android.domain.chat.CallLogType
import com.chatflow.android.domain.chat.CallParticipant
import com.chatflow.android.domain.chat.ChatMessage
import com.chatflow.android.domain.chat.Conversation
import com.chatflow.android.domain.chat.ConversationRepository
import com.chatflow.android.domain.chat.MessageType
import com.chatflow.android.domain.social.Friend
import com.chatflow.android.domain.social.FriendRequest
import com.chatflow.android.domain.social.PublicProfile
import com.chatflow.android.domain.social.SocialRepository
import io.socket.client.IO
import io.socket.client.Socket
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [37])
class CallLogIntegrationTest {
    private lateinit var server: MockWebServer
    private lateinit var api: BackendApiClient
    private lateinit var scope: CoroutineScope

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
        api = BackendApiClient(server.url("/").toString(), { "fake-test-token" })
        scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
    }

    @After
    fun tearDown() {
        scope.cancel()
        runCatching { server.shutdown() }
    }

    @Test
    fun legacyChatMessages_remainCompatibleWithoutCallLogFields() = runBlocking {
        server.enqueue(
            MockResponse().setBody(
                """
                {
                  "messages": [
                    {
                      "id": "msg_1",
                      "senderId": "u_alice",
                      "content": "Xin chào",
                      "createdAt": "2026-12-03T10:00:00.000Z"
                    }
                  ]
                }
                """.trimIndent(),
            ),
        )
        val repo = BackendConversationRepository(api = api, socketProvider = { null })
        val older = repo.loadMoreMessages(conversationId = "conv_1", beforeMessageId = "msg_2", limit = 30)
        assertEquals(1, older.size)
        assertEquals("msg_1", older[0].id)
        assertEquals("Xin chào", older[0].text)
        assertEquals(MessageType.TEXT, older[0].messageType)
        assertNull(older[0].callLog)
    }

    @Test
    fun callLogFormatter_formatsAllFiveStatusesAndBothMediaTypes() {
        val completedAudio = CallLog(
            id = "1",
            callId = "c1",
            conversationId = "conv1",
            callerId = "u1",
            callType = CallLogType.AUDIO,
            callStatus = CallLogStatus.COMPLETED,
            durationSeconds = 755L,
        )
        assertEquals("Cuộc gọi thoại", CallLogFormatter.titleText(completedAudio))
        assertEquals("12 phút 35 giây", CallLogFormatter.subtitleText(completedAudio))

        val completedVideo = completedAudio.copy(callType = CallLogType.VIDEO, durationSeconds = 45L)
        assertEquals("Cuộc gọi video", CallLogFormatter.titleText(completedVideo))
        assertEquals("45 giây", CallLogFormatter.subtitleText(completedVideo))

        val missedVideoGroup = completedAudio.copy(
            callType = CallLogType.VIDEO,
            callStatus = CallLogStatus.MISSED,
            durationSeconds = 0L,
            participants = listOf(CallParticipant("u1", "Alice"), CallParticipant("u2", "Bob")),
        )
        assertEquals("Cuộc gọi video nhỡ", CallLogFormatter.titleText(missedVideoGroup))
        assertEquals("Từ Alice", CallLogFormatter.subtitleText(missedVideoGroup, currentUserId = "u2", isGroup = true))

        val rejected = completedAudio.copy(
            callType = CallLogType.AUDIO,
            callStatus = CallLogStatus.REJECTED,
            endedBy = "u2",
            durationSeconds = 0L,
        )
        assertEquals("Cuộc gọi bị từ chối", CallLogFormatter.titleText(rejected))
        assertEquals("Cuộc gọi thoại • Bạn đã từ chối", CallLogFormatter.subtitleText(rejected, currentUserId = "u2"))

        val cancelled = completedAudio.copy(
            callType = CallLogType.VIDEO,
            callStatus = CallLogStatus.CANCELLED,
            durationSeconds = 0L,
        )
        assertEquals("Cuộc gọi đã bị hủy", CallLogFormatter.titleText(cancelled))
        assertEquals("Cuộc gọi video • Bạn đã hủy", CallLogFormatter.subtitleText(cancelled, currentUserId = "u1"))

        val interrupted = completedAudio.copy(
            callStatus = CallLogStatus.INTERRUPTED,
            durationSeconds = 90L,
        )
        assertEquals("Cuộc gọi đã kết thúc", CallLogFormatter.titleText(interrupted))
        assertEquals("1 phút 30 giây", CallLogFormatter.subtitleText(interrupted))
    }

    @Test
    fun backendCallLogRepository_respectsFeatureGateAndParsesRestWhenEnabled() = runBlocking {
        val disabledRepo = BackendCallLogRepository(
            callLogApi = BackendCallLogApi(api),
            socketProvider = { null },
            isBackendEndpointEnabled = false,
        )
        val disabledPage = disabledRepo.getCallLogs("conv_1")
        assertTrue(disabledPage.items.isEmpty())
        assertFalse(disabledPage.hasMore)
        assertEquals(0, server.requestCount)

        server.enqueue(
            MockResponse().setBody(
                """
                {
                  "callLogs": [
                    {
                      "id": "cl_1",
                      "callId": "call_abc",
                      "conversationId": "conv_1",
                      "callerId": "u1",
                      "participants": [{"userId": "u1", "displayName": "Alice"}, {"userId": "u2", "displayName": "Bob"}],
                      "callType": "VIDEO",
                      "callStatus": "COMPLETED",
                      "startedAt": "2026-12-03T12:00:00.000Z",
                      "answeredAt": "2026-12-03T12:00:05.000Z",
                      "endedAt": "2026-12-03T12:02:05.000Z",
                      "durationSeconds": 120,
                      "createdAt": "2026-12-03T12:02:05.000Z"
                    }
                  ],
                  "pagination": { "hasMore": true, "nextCursor": "cl_1", "limit": 30 }
                }
                """.trimIndent(),
            ),
        )
        val enabledRepo = BackendCallLogRepository(
            callLogApi = BackendCallLogApi(api),
            socketProvider = { null },
            isBackendEndpointEnabled = true,
        )
        val page = enabledRepo.getCallLogs("conv_1", limit = 30, beforeCursor = "cursor_0")
        assertEquals(1, server.requestCount)
        val req = server.takeRequest()
        assertTrue(req.path!!.startsWith("/api/chat/conversations/conv_1/call-logs"))
        assertTrue(page.hasMore)
        assertEquals("cl_1", page.nextCursor)
        assertEquals(1, page.items.size)
        assertEquals(120L, page.items[0].durationSeconds)
        assertEquals(CallLogType.VIDEO, page.items[0].callType)
    }

    @Test
    fun timelineMerger_dedupesSameCallIdAndSortsChronologically() {
        val msg1 = ChatMessage(id = "m1", senderId = "u1", text = "Hi", createdAtEpochMillis = 1000L)
        val msg2 = ChatMessage(id = "m2", senderId = "u2", text = "Hello", createdAtEpochMillis = 3000L)
        val logInitial = CallLog(
            id = "cl1",
            callId = "call_same",
            conversationId = "conv_1",
            callerId = "u1",
            callType = CallLogType.AUDIO,
            callStatus = CallLogStatus.COMPLETED,
            durationSeconds = 0L,
            createdAtEpochMillis = 2000L,
        )
        val logDuplicateUpdated = logInitial.copy(
            durationSeconds = 42L,
            endedAtEpochMillis = 2000L,
        )

        val timeline = CallLogTimelineMerger.mergeIntoTimeline(
            messages = listOf(msg2, msg1, logInitial.toSystemChatMessage()),
            callLogs = listOf(logInitial, logDuplicateUpdated),
        )

        assertEquals(3, timeline.size)
        assertEquals("m1", timeline[0].id)
        assertEquals("call_log_call_same", timeline[1].id)
        assertEquals(MessageType.CALL_LOG, timeline[1].messageType)
        assertEquals(42L, timeline[1].callLog?.durationSeconds)
        assertEquals("m2", timeline[2].id)
    }

    @Test
    fun socketPayloadParser_handlesWrappedAndFlatPayloads() {
        val wrapped = JSONObject(
            """
            {
              "event": "call_log_created",
              "conversationId": "conv_9",
              "callLog": {
                "id": "cl_9",
                "callId": "call_9",
                "callerId": "u1",
                "callType": "AUDIO",
                "callStatus": "MISSED",
                "durationSeconds": 99,
                "createdAt": "2026-12-03T14:32:00.000Z"
              }
            }
            """.trimIndent(),
        )
        val parsed = CallLogJsonParser.parseSocketPayload(wrapped, expectedConversationId = "conv_9")
        assertNotNull(parsed)
        assertEquals("conv_9", parsed!!.conversationId)
        assertEquals(CallLogStatus.MISSED, parsed.callStatus)
        // Never allow non-zero duration on MISSED call
        assertEquals(0L, parsed.durationSeconds)

        assertNull(CallLogJsonParser.parseSocketPayload(wrapped, expectedConversationId = "conv_other"))
    }

    @Test
    fun socketObserver_registersOnceAndCleansUpOnCancel() = runBlocking {
        val socket: Socket = IO.socket("http://127.0.0.1:65432")
        val repo = BackendCallLogRepository(
            callLogApi = BackendCallLogApi(api),
            socketProvider = { socket },
            isBackendEndpointEnabled = false,
        )
        assertFalse(socket.hasListeners(CallLogSocketEvents.ON_CALL_LOG_CREATED))

        val collectJob = scope.launch {
            repo.observeCallLogEvents("conv_1").collect {}
        }
        delay(50)
        assertTrue(socket.hasListeners(CallLogSocketEvents.ON_CALL_LOG_CREATED))
        assertTrue(socket.hasListeners(CallLogSocketEvents.ON_CALL_LOG_UPDATED))
        assertEquals(1, socket.listeners(CallLogSocketEvents.ON_CALL_LOG_CREATED).size)

        collectJob.cancel()
        delay(50)
        assertFalse(socket.hasListeners(CallLogSocketEvents.ON_CALL_LOG_CREATED))
        assertFalse(socket.hasListeners(CallLogSocketEvents.ON_CALL_LOG_UPDATED))
    }

    @Test
    fun chatViewModel_mergesSocketCallLogsAndPreservesDuringPagination() = runBlocking {
        val fakeConvRepo = FakeConversationRepo(
            initialMessages = listOf(
                ChatMessage(id = "m_new", senderId = "u2", text = "Sau cuộc gọi", createdAtEpochMillis = 3000L),
            ),
            olderMessages = listOf(
                ChatMessage(id = "m_old", senderId = "u1", text = "Trước cuộc gọi", createdAtEpochMillis = 1000L),
            ),
        )
        val fakeCallLogRepo = FakeCallLogRepo()
        val vm = ChatViewModel(
            user = ChatUser(uid = "u1", email = "u1@test.local", displayName = "U1"),
            conversationsRepository = fakeConvRepo,
            socialRepository = FakeSocialRepo(),
            parentScopeOverride = scope,
            callLogRepository = fakeCallLogRepo,
        )

        vm.startListening()
        vm.openExisting(id = "conv_1", peer = null, title = "Peer", isGroup = false)
        delay(50)

        fakeCallLogRepo.emitSocketEvent(
            CallLogSyncEvent.Upserted(
                CallLog(
                    id = "cl_mid",
                    callId = "call_mid",
                    conversationId = "conv_1",
                    callerId = "u1",
                    callType = CallLogType.AUDIO,
                    callStatus = CallLogStatus.COMPLETED,
                    durationSeconds = 65L,
                    createdAtEpochMillis = 2000L,
                ),
            ),
        )
        delay(50)
        assertEquals(listOf("call_log_call_mid", "m_new"), vm.state.value.messages.map { it.id })

        vm.loadMoreMessages()
        delay(50)
        assertEquals(listOf("m_old", "call_log_call_mid", "m_new"), vm.state.value.messages.map { it.id })
        vm.stopListening()
    }
}

private class FakeCallLogRepo : CallLogRepository {
    override val isBackendEndpointEnabled: Boolean = true
    private val events = MutableSharedFlow<CallLogSyncEvent>(extraBufferCapacity = 8)

    suspend fun emitSocketEvent(event: CallLogSyncEvent) {
        events.emit(event)
    }

    override suspend fun getCallLogs(conversationId: String, limit: Int, beforeCursor: String?): CallLogPage {
        return CallLogPage(items = emptyList(), hasMore = false, nextCursor = null)
    }

    override fun observeCallLogEvents(conversationId: String): Flow<CallLogSyncEvent> = events
}

private class FakeConversationRepo(
    private val initialMessages: List<ChatMessage>,
    private val olderMessages: List<ChatMessage>,
) : ConversationRepository {
    override fun observeConversations(userId: String): Flow<List<Conversation>> = flowOf(emptyList())
    override fun observeMessages(conversationId: String, limit: Long): Flow<List<ChatMessage>> = flowOf(initialMessages)
    override suspend fun openDirectConversation(currentUid: String, friendUid: String): String = "conv_1"
    override suspend fun sendMessage(conversationId: String, senderUid: String, text: String, clientMessageId: String) {}
    override suspend fun uploadAttachment(conversationId: String, fileName: String, mediaType: String, bytes: ByteArray): String = ""
    override suspend fun editMessage(conversationId: String, messageId: String, newText: String) {}
    override suspend fun recallMessage(conversationId: String, messageId: String) {}
    override suspend fun pinMessage(conversationId: String, messageId: String, pin: Boolean) {}
    override suspend fun markAsRead(conversationId: String) {}
    override suspend fun loadMoreMessages(conversationId: String, beforeMessageId: String?, limit: Long): List<ChatMessage> = olderMessages
    override fun observeTyping(conversationId: String): Flow<String?> = flowOf(null)
    override suspend fun sendTyping(conversationId: String, isTyping: Boolean) {}
    override fun observeUserStatus(): Flow<Pair<String, String>> = flowOf()
    override suspend fun deleteConversation(conversationId: String): Boolean = true
}

private class FakeSocialRepo : SocialRepository {
    override suspend fun claimUsername(uid: String, username: String, displayName: String): PublicProfile =
        PublicProfile(uid = uid, username = username, displayName = displayName)

    override suspend fun findByUsername(username: String): PublicProfile? = null
    override suspend fun getPublicProfile(uid: String): PublicProfile? = null
    override fun observeRequests(uid: String, outgoing: Boolean): Flow<List<FriendRequest>> = flowOf(emptyList())
    override fun observeFriends(uid: String): Flow<List<Friend>> = flowOf(emptyList())
    override suspend fun sendRequest(fromUid: String, toUid: String) {}
    override suspend fun respondToRequest(request: FriendRequest, accept: Boolean) {}
}
