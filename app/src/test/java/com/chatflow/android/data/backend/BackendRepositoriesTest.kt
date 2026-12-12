package com.chatflow.android.data.backend

import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.flow.first
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [37])
class BackendRepositoriesTest {
    private lateinit var server: MockWebServer
    private lateinit var api: BackendApiClient
    private lateinit var social: BackendSocialRepository
    private lateinit var profile: BackendProfileRepository
    private lateinit var conversations: BackendConversationRepository

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
        api = BackendApiClient(server.url("/").toString(), { null })
        social = BackendSocialRepository(api)
        profile = BackendProfileRepository(api)
        conversations = BackendConversationRepository(api) { null }
    }

    @After
    fun tearDown() {
        runCatching { server.shutdown() }
    }

    @Test
    fun profileGetAndPatchMapBioAndPhoneThenReloadServerState() = runBlocking {
        server.enqueue(json("""
            {"user":{"id":"8b2f48b1-33d4-4c71-a6b5-1019cce0f321","username":"linh","email":"linh@example.test",
             "displayName":"Linh","avatarUrl":null,"bio":"Old bio","phoneNumber":"12345","status":"OFFLINE","createdAt":"2026-10-30T10:15:30Z","updatedAt":null}}
        """))
        val current = profile.getMyProfile()
        assertEquals("8b2f48b1-33d4-4c71-a6b5-1019cce0f321", current.id)
        assertNull(current.avatarUrl)
        assertEquals("Old bio", current.bio)
        assertEquals("12345", current.phoneNumber)
        assertEquals("/api/users/me", server.takeRequest().path)

        server.enqueue(json("""{"message":"updated"}"""))
        server.enqueue(json("""
            {"user":{"id":"8b2f48b1-33d4-4c71-a6b5-1019cce0f321","username":"linh","email":"linh@example.test",
             "displayName":"Linh N.","avatarUrl":null,"bio":"","phoneNumber":"+84 123","status":"OFFLINE","createdAt":null,"updatedAt":null}}
        """))
        val updated = profile.updateMyProfile(displayName = "Linh N.", bio = "", phoneNumber = "+84 123")
        val request = server.takeRequest()
        val body = JSONObject(request.body.readUtf8())
        assertEquals("PATCH", request.method)
        assertEquals("/api/users/me", request.path)
        assertEquals("Linh N.", body.getString("displayName"))
        assertEquals("", body.getString("bio"))
        assertEquals("+84 123", body.getString("phoneNumber"))
        assertEquals(3, body.length())
        val reloadRequest = server.takeRequest()
        assertEquals("GET", reloadRequest.method)
        assertEquals("/api/users/me", reloadRequest.path)
        assertEquals(current.id, updated.id)
        assertEquals("", updated.bio)
        assertEquals("+84 123", updated.phoneNumber)
    }

    @Test
    fun avatarUploadUsesAuthenticatedMultipartFileFieldAndReloadsProfile() = runBlocking {
        val userId = "8b2f48b1-33d4-4c71-a6b5-1019cce0f321"
        val authedApi = BackendApiClient(server.url("/").toString(), { "unit-test-token" })
        val repository = BackendProfileRepository(authedApi)
        server.enqueue(json("""{"message":"uploaded"}"""))
        server.enqueue(json("""
            {"user":{"id":"$userId","username":"linh","email":"linh@example.test","displayName":"Linh",
             "avatarUrl":"${server.url("/api/users/$userId/avatar/photo.png")}","bio":"","phoneNumber":null}}
        """))

        val updated = repository.uploadAvatar(BackendAvatarFile("avatar.png", "image/png", "png-bytes".toByteArray()))
        val upload = server.takeRequest()
        val multipart = upload.body.readUtf8()

        assertEquals("PATCH", upload.method)
        assertEquals("/api/users/me/avatar", upload.requestUrl?.encodedPath)
        assertTrue(upload.getHeader("Content-Type")!!.startsWith("multipart/form-data; boundary="))
        assertTrue(multipart.contains("name=\"file\"; filename=\"avatar.png\""))
        assertTrue(multipart.contains("Content-Type: image/png"))
        assertTrue(multipart.contains("png-bytes"))
        assertEquals("Bearer unit-test-token", upload.getHeader("Authorization"))
        assertEquals("GET", server.takeRequest().method)
        assertEquals("$userId", updated.id)
        assertTrue(updated.avatarUrl!!.endsWith("/api/users/$userId/avatar/photo.png"))
    }

    @Test
    fun avatarUploadRejectsUnsupportedMimeAndFilesOverFiveMibBeforeRequest() = runBlocking {
        val unsupported = runCatching {
            profile.uploadAvatar(BackendAvatarFile("avatar.svg", "image/svg+xml", byteArrayOf(1)))
        }.exceptionOrNull()
        val oversized = runCatching {
            profile.uploadAvatar(BackendAvatarFile("avatar.png", "image/png", ByteArray(5 * 1024 * 1024 + 1)))
        }.exceptionOrNull()

        assertTrue(unsupported is IllegalArgumentException)
        assertTrue(oversized is IllegalArgumentException)
        assertEquals(0, server.requestCount)
    }

    @Test
    fun avatarUploadFailureIsNotFollowedByProfileReload() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(413).setBody("""{"code":"FILE_TOO_LARGE","message":"Image too large"}"""))
        val failure = runCatching {
            profile.uploadAvatar(BackendAvatarFile("avatar.webp", "image/webp", byteArrayOf(1)))
        }.exceptionOrNull()

        assertTrue(failure is BackendAuthException)
        assertEquals("FILE_TOO_LARGE", (failure as BackendAuthException).code)
        assertEquals(1, server.requestCount)
    }

    @Test
    fun authenticatedAvatarLoadUsesOnlyTheServerIssuedSameOriginRoute() = runBlocking {
        val userId = "8b2f48b1-33d4-4c71-a6b5-1019cce0f321"
        val authedApi = BackendApiClient(server.url("/").toString(), { "unit-test-token" })
        val repository = BackendProfileRepository(authedApi)
        val avatarUrl = server.url("/api/users/$userId/avatar/photo.png").toString()
        server.enqueue(MockResponse().setResponseCode(200).setHeader("Content-Type", "image/png").setBody("image-bytes"))
        val bytes = repository.loadAvatar(BackendUserProfile(
            id = userId, username = "linh", email = "linh@example.test", displayName = "Linh",
            avatarUrl = avatarUrl, bio = "", phoneNumber = null, status = null,
            createdAtEpochMillis = null, updatedAtEpochMillis = null,
        ))
        val request = server.takeRequest()
        assertEquals("GET", request.method)
        assertEquals("/api/users/$userId/avatar/photo.png", request.requestUrl?.encodedPath)
        assertEquals("Bearer unit-test-token", request.getHeader("Authorization"))
        assertEquals("image-bytes", bytes?.toString(Charsets.UTF_8))

        val untrusted = BackendUserProfile(
            id = userId, username = "linh", email = null, displayName = "Linh",
            avatarUrl = "https://untrusted.example/avatar.png", bio = null, phoneNumber = null,
            status = null, createdAtEpochMillis = null, updatedAtEpochMillis = null,
        )
        assertTrue(runCatching { repository.loadAvatar(untrusted) }.exceptionOrNull() is BackendContractException)
        assertEquals(1, server.requestCount)
    }

    @Test
    fun searchUsesExactQueryKeysAndKeepsUuidAndCursor() = runBlocking {
        server.enqueue(json("""
            {"users":[{"id":"4a13f1b8-204a-4ec3-8bea-7e785ec7c431","username":"testuser01",
              "displayName":"Test User 01","avatarUrl":null,"status":"OFFLINE"}],"nextCursor":"cursor-next"}
        """))
        val page = social.searchUsers("linh user", limit = 20, before = "cursor/one")
        val request = server.takeRequest()

        assertEquals("/api/users/search", request.requestUrl?.encodedPath)
        assertEquals("linh user", request.requestUrl?.queryParameter("q"))
        assertEquals("20", request.requestUrl?.queryParameter("limit"))
        assertEquals("cursor/one", request.requestUrl?.queryParameter("before"))
        assertEquals("4a13f1b8-204a-4ec3-8bea-7e785ec7c431", page.users.single().id)
        assertEquals("cursor-next", page.nextCursor)
        assertEquals("testuser01", page.users.single().toPublicProfile()?.username)
        assertNull(page.users.single().avatarUrl)
    }

    @Test
    fun requestsFriendsAndActionsMapOnlyConfirmedFieldsAndPaths() = runBlocking {
        val requestId = "7ab2bc46-31cc-419a-b088-ac4da4c31234"
        val senderId = "8b2f48b1-33d4-4c71-a6b5-1019cce0f321"
        val receiverId = "4a13f1b8-204a-4ec3-8bea-7e785ec7c431"
        server.enqueue(json("""
            {"requests":[{"id":"$requestId","senderId":"$senderId","receiverId":"$receiverId",
              "status":"PENDING","createdAt":"2026-10-30T10:15:30Z","updatedAt":null,"sender":{"ignored":true}}]}
        """))
        val incoming = social.getIncomingRequests().single()
        assertEquals(requestId, incoming.id)
        assertEquals(senderId, incoming.senderId)
        assertEquals(receiverId, incoming.toDomain().recipientId)
        assertEquals("pending", incoming.status)
        assertNull(incoming.updatedAtEpochMillis)
        assertEquals("/api/friends/requests/incoming", server.takeRequest().path)

        server.enqueue(json("""{"requests":null}"""))
        assertTrue(social.getOutgoingRequests().isEmpty())
        assertEquals("/api/friends/requests/outgoing", server.takeRequest().path)

        server.enqueue(json("""
            {"friends":[{"id":"$receiverId","username":"testuser01","displayName":"Test User 01",
              "avatarUrl":null,"status":"OFFLINE","lastSeenAt":null}]}
        """))
        val friend = social.getFriends().single()
        assertEquals(receiverId, friend.id)
        assertNull(friend.lastSeenAtEpochMillis)
        assertEquals("/api/friends", server.takeRequest().path)

        server.enqueue(json("""{"message":"Friend request sent","request":{"id":"$requestId","senderId":"$senderId","receiverId":"$receiverId","status":"PENDING","createdAt":null,"updatedAt":null}}"""))
        val sent = social.sendFriendRequest(receiverId)
        val sendHttp = server.takeRequest()
        assertEquals("POST", sendHttp.method)
        assertEquals("/api/friends/requests", sendHttp.path)
        assertEquals(receiverId, JSONObject(sendHttp.body.readUtf8()).getString("receiverId"))
        assertEquals(requestId, sent.request?.id)

        listOf("accept", "reject", "cancel").forEach { action ->
            server.enqueue(json("""{"message":"ok"}"""))
            val result = when (action) {
                "accept" -> social.acceptRequest(requestId)
                "reject" -> social.rejectRequest(requestId)
                else -> social.cancelRequest(requestId)
            }
            val actionHttp = server.takeRequest()
            assertEquals("POST", actionHttp.method)
            assertEquals("/api/friends/requests/$requestId/$action", actionHttp.path)
            assertEquals(0L, actionHttp.body.size)
            assertEquals("ok", result.message)
        }

        server.enqueue(json("""{"message":"Friend removed"}"""))
        val removed = social.removeFriend(receiverId)
        val deleteHttp = server.takeRequest()
        assertEquals("DELETE", deleteHttp.method)
        assertEquals("/api/friends/$receiverId", deleteHttp.path)
        assertEquals("Friend removed", removed.message)
    }

    @Test
    fun httpStatusesAreClassifiedWithoutAssumingErrorEnvelope() = runBlocking {
        val cases = listOf(
            401 to BackendErrorKind.AUTHENTICATION,
            403 to BackendErrorKind.AUTHENTICATION,
            404 to BackendErrorKind.NOT_FOUND,
            429 to BackendErrorKind.RATE_LIMIT,
            422 to BackendErrorKind.VALIDATION,
            409 to BackendErrorKind.BUSINESS,
        )
        cases.forEach { (status, kind) ->
            server.enqueue(MockResponse().setResponseCode(status).setBody("""{"code":"ERR_$status","message":"stable backend message"}"""))
            val failure = runCatching { social.getFriends() }.exceptionOrNull() as BackendAuthException
            assertEquals(status, failure.httpStatus)
            assertEquals(kind, failure.kind)
            assertEquals("ERR_$status", failure.code)
            assertEquals("stable backend message", failure.message)
        }
    }

    @Test
    fun bearerTokenIsReadForEachRequest() {
        var currentToken = "test-token-one"
        val authenticatedApi = BackendApiClient(server.url("/").toString(), { currentToken })
        server.enqueue(json("""{"ok":true}"""))
        authenticatedApi.get("/api/users/me")
        assertEquals("Bearer test-token-one", server.takeRequest().getHeader("Authorization"))

        currentToken = "test-token-two"
        server.enqueue(json("""{"ok":true}"""))
        authenticatedApi.get("/api/users/me")
        assertEquals("Bearer test-token-two", server.takeRequest().getHeader("Authorization"))
    }

    @Test
    fun malformedSuccessEnvelopeIsAContractFailureAndNetworkIsDistinct() = runBlocking {
        server.enqueue(json("{}"))
        val contractFailure = runCatching { social.getFriends() }.exceptionOrNull()
        assertTrue(contractFailure is BackendContractException)

        server.shutdown()
        val networkFailure = runCatching { social.getFriends() }.exceptionOrNull()
        assertTrue(networkFailure is BackendNetworkException)
    }

    @Test
    fun nonUuidIdsAreRejectedBeforeAnyHttpRequest() = runBlocking {
        val failure = runCatching { social.cancelRequest("not-a-uuid") }.exceptionOrNull()
        assertTrue(failure is IllegalArgumentException)
        assertEquals(0, server.requestCount)
    }

    @Test
    fun backendChatUsesPersistedConversationAndMessageEndpoints() = runBlocking {
        val conversationId = "8b2f48b1-33d4-4c71-a6b5-1019cce0f321"
        val friendId = "4a13f1b8-204a-4ec3-8bea-7e785ec7c431"
        server.enqueue(json("""
            {"conversations":[{"id":"$conversationId","createdAt":"2026-10-30T10:15:30Z","updatedAt":"2026-10-30T10:16:30Z",
              "members":[{"user":{"id":"backend-self"}},{"user":{"id":"$friendId"}}],
              "messages":[{"content":"hello","sender":{"id":"$friendId"}}]}],"nextCursor":null}
        """))
        val listed = conversations.observeConversations("backend-self").first().single()
        val listRequest = server.takeRequest()
        assertEquals("/api/chat/conversations?limit=100", listRequest.path)
        assertEquals(listOf("backend-self", friendId), listed.memberIds)
        assertEquals("hello", listed.lastMessage)
        assertEquals(friendId, listed.lastSenderId)

        server.enqueue(json("""{"conversation":{"id":"$conversationId"}}"""))
        assertEquals(conversationId, conversations.openDirectConversation("backend-self", friendId))
        val openRequest = server.takeRequest()
        assertEquals("POST", openRequest.method)
        assertEquals("/api/chat/direct", openRequest.path)
        assertEquals(friendId, JSONObject(openRequest.body.readUtf8()).getString("friendId"))

        server.enqueue(json("""
            {"messages":[{"id":"message-1","conversationId":"$conversationId","sender":{"id":"$friendId"},
              "content":"persisted reply","createdAt":"2026-10-30T10:17:30Z"}],"nextCursor":null}
        """))
        val message = conversations.observeMessages(conversationId, 50).first().single()
        val historyRequest = server.takeRequest()
        assertEquals("/api/chat/conversations/$conversationId/messages?limit=50", historyRequest.path)
        assertEquals("message-1", message.id)
        assertEquals("persisted reply", message.text)

        server.enqueue(json("""{"duplicate":true,"message":"Message already persisted"}"""))
        conversations.sendMessage(conversationId, "backend-self", " reply ", "stable-client-message-id")
        val sendRequest = server.takeRequest()
        assertEquals("POST", sendRequest.method)
        assertEquals("/api/chat/conversations/$conversationId/messages", sendRequest.path)
        val sendBody = JSONObject(sendRequest.body.readUtf8())
        assertEquals("reply", sendBody.getString("content"))
        assertEquals("stable-client-message-id", sendBody.getString("clientMessageId"))
    }

    @Test
    fun groupConversationParsingIncludesNameAndIsGroup() = runBlocking {
        val groupId = "group-uuid-456"
        server.enqueue(json("""
            {"conversations":[{"id":"$groupId","name":"Team Engineering","type":"GROUP",
              "members":[{"user":{"id":"backend-self"}},{"user":{"id":"dev-1"}}],
              "messages":[{"content":"Sprint planning today","sender":{"id":"dev-1"}}]}],
             "nextCursor":null}
        """))
        val listed = conversations.observeConversations("backend-self").first().single()
        assertEquals(groupId, listed.id)
        assertEquals("Team Engineering", listed.name)
        assertTrue(listed.isGroup)
        assertEquals("Sprint planning today", listed.lastMessage)
    }

    private fun json(body: String) = MockResponse().setResponseCode(200).setHeader("Content-Type", "application/json").setBody(body.trimIndent())
}
