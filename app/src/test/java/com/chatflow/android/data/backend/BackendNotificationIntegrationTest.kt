package com.chatflow.android.data.backend

import com.chatflow.android.feature.notifications.BackendNotificationViewModel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableSharedFlow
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
class BackendNotificationIntegrationTest {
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
    fun restNotificationDtoParsesCompletePayloadWithActorObject() {
        val json = JSONObject("""
            {
                "id": "notif-001",
                "type": "FRIEND_REQUEST",
                "title": "Lời mời kết bạn",
                "body": "Nguyen Van A đã gửi cho bạn lời mời kết bạn",
                "isRead": false,
                "createdAt": "2026-11-16T08:30:00Z",
                "conversationId": "conv-123",
                "actor": {
                    "id": "user-a",
                    "username": "nguyena",
                    "displayName": "Nguyen Van A",
                    "avatarUrl": "https://example.com/avatar.png"
                }
            }
        """.trimIndent())

        val notif = BackendNotification.fromJson(json)
        assertNotNull(notif)
        assertEquals("notif-001", notif!!.id)
        assertEquals("FRIEND_REQUEST", notif.type)
        assertEquals("Lời mời kết bạn", notif.title)
        assertEquals("Nguyen Van A đã gửi cho bạn lời mời kết bạn", notif.body)
        assertFalse(notif.isRead)
        assertEquals("conv-123", notif.conversationId)
        assertEquals("user-a", notif.actorId)
        assertEquals("user-a", notif.effectiveActorId)
        assertEquals("Nguyen Van A", notif.effectiveActorName)
        assertEquals("nguyena", notif.actor?.username)
        assertNotNull(notif.createdAtEpochMillis)
    }

    @Test
    fun socketNotificationDtoParsesPayloadWithActorIdOnly() {
        val json = JSONObject("""
            {
                "id": "notif-002",
                "type": "MESSAGE",
                "title": "Tin nhắn mới",
                "body": "Xin chào!",
                "isRead": false,
                "createdAt": 1731745800000,
                "conversationId": "conv-456",
                "actorId": "user-b"
            }
        """.trimIndent())

        val notif = BackendNotification.fromJson(json)
        assertNotNull(notif)
        assertEquals("notif-002", notif!!.id)
        assertEquals("MESSAGE", notif.type)
        assertEquals("Xin chào!", notif.body)
        assertFalse(notif.isRead)
        assertEquals("conv-456", notif.conversationId)
        assertEquals("user-b", notif.actorId)
        assertEquals("user-b", notif.effectiveActorId)
        assertEquals(1731745800000L, notif.createdAtEpochMillis)
    }

    @Test
    fun actorMappingHandlesMissingActorAndActorIdGracefully() {
        val json = JSONObject("""
            {
                "id": "notif-003",
                "type": "SYSTEM",
                "title": "Hệ thống bảo trì",
                "body": "Hệ thống bảo trì định kỳ.",
                "isRead": true
            }
        """.trimIndent())

        val notif = BackendNotification.fromJson(json)
        assertNotNull(notif)
        assertEquals("notif-003", notif!!.id)
        assertNull(notif.actorId)
        assertNull(notif.effectiveActorId)
        assertNull(notif.actor)
        assertTrue(notif.isRead)
    }

    @Test
    fun repositoryGetNotificationsParsesUnreadCountAndNextCursor() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(200).setBody("""
            {
                "notifications": [
                    {
                        "id": "notif-101",
                        "type": "MESSAGE",
                        "title": "Tin nhắn 1",
                        "body": "Nội dung 1",
                        "isRead": false,
                        "createdAt": "2026-11-16T09:00:00Z"
                    },
                    {
                        "id": "notif-102",
                        "type": "MESSAGE",
                        "title": "Tin nhắn 2",
                        "body": "Nội dung 2",
                        "isRead": true,
                        "createdAt": "2026-11-16T08:50:00Z"
                    }
                ],
                "unreadCount": 5,
                "nextCursor": "notif-102"
            }
        """.trimIndent()))

        val repo = BackendNotificationRepository(api) { null }
        val page = repo.getNotifications(limit = 10, before = "prev-cursor")

        val recorded = server.takeRequest()
        assertEquals("GET", recorded.method)
        assertTrue(recorded.path!!.contains("/api/notifications"))
        assertTrue(recorded.path!!.contains("limit=10"))
        assertTrue(recorded.path!!.contains("before=prev-cursor"))

        assertEquals(2, page.notifications.size)
        assertEquals(5, page.unreadCount)
        assertEquals("notif-102", page.nextCursor)
    }

    @Test
    fun repositoryMarkSingleNotificationReadHitsCorrectEndpoint() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(200).setBody("""
            {
                "success": true,
                "unreadCount": 3
            }
        """.trimIndent()))

        val repo = BackendNotificationRepository(api) { null }
        val updatedUnread = repo.markAsRead("notif-target-123")

        val recorded = server.takeRequest()
        assertEquals("PATCH", recorded.method)
        assertEquals("/api/notifications/notif-target-123/read", recorded.path)
        assertEquals(3, updatedUnread)
    }

    @Test
    fun viewModelDeduplicatesNewNotificationsAndPreventsDoubleUnreadCount() = runBlocking {
        val sharedFlow = MutableSharedFlow<NotificationLiveEvent>()
        val fakeRepo = object : BackendNotificationRepository(api, { null }) {
            override suspend fun getNotifications(limit: Int, before: String?): NotificationPage {
                return NotificationPage(
                    notifications = listOf(
                        BackendNotification(
                            id = "n-1",
                            type = "GENERAL",
                            title = "Initial",
                            body = "Body",
                            isRead = false,
                            createdAtEpochMillis = 1000L,
                        ),
                    ),
                    unreadCount = 1,
                    nextCursor = null,
                )
            }

            override fun observeLiveEvents() = sharedFlow
        }

        server.enqueue(MockResponse().setResponseCode(200).setBody("{}"))
        val viewModel = BackendNotificationViewModel(fakeRepo, scope)
        viewModel.start()

        // Initial state
        assertEquals(1, viewModel.state.value.notifications.size)
        assertEquals(1, viewModel.state.value.unreadCount)

        // 1. Emit NEW notification
        val newNotif = BackendNotification(
            id = "n-2",
            type = "MESSAGE",
            title = "New",
            body = "Hello",
            isRead = false,
            createdAtEpochMillis = 2000L,
        )
        sharedFlow.emit(NotificationLiveEvent.NewNotification(newNotif, serverUnreadCount = null))

        assertEquals(2, viewModel.state.value.notifications.size)
        assertEquals(2, viewModel.state.value.unreadCount)

        // 2. Emit the SAME notification again (should NOT duplicate in list or double count)
        sharedFlow.emit(NotificationLiveEvent.NewNotification(newNotif, serverUnreadCount = null))
        assertEquals(2, viewModel.state.value.notifications.size)
        assertEquals(2, viewModel.state.value.unreadCount)

        // 3. Mark notification read via socket event
        sharedFlow.emit(NotificationLiveEvent.NotificationRead("n-2", serverUnreadCount = 1))
        assertTrue(viewModel.state.value.notifications.first { it.id == "n-2" }.isRead)
        assertEquals(1, viewModel.state.value.unreadCount)

        viewModel.stop()
    }

    @Test
    fun unreadCountNeverBecomesNegative() = runBlocking {
        val sharedFlow = MutableSharedFlow<NotificationLiveEvent>()
        val fakeRepo = object : BackendNotificationRepository(api, { null }) {
            override suspend fun getNotifications(limit: Int, before: String?): NotificationPage {
                return NotificationPage(emptyList(), unreadCount = 0, nextCursor = null)
            }
            override fun observeLiveEvents() = sharedFlow
        }

        val viewModel = BackendNotificationViewModel(fakeRepo, scope)
        viewModel.start()
        assertEquals(0, viewModel.state.value.unreadCount)

        // Socket reports read on unknown/already read notification with 0 unread
        sharedFlow.emit(NotificationLiveEvent.NotificationRead("unknown-id", serverUnreadCount = null))
        assertEquals(0, viewModel.state.value.unreadCount)

        viewModel.stop()
    }
}
