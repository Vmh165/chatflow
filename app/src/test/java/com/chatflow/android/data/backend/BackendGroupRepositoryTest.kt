package com.chatflow.android.data.backend

import com.chatflow.android.domain.group.GroupRole
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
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
class BackendGroupRepositoryTest {
    private lateinit var server: MockWebServer
    private lateinit var api: BackendApiClient
    private lateinit var repository: BackendGroupRepository

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
        api = BackendApiClient(server.url("/").toString(), { "fake-token" })
        repository = BackendGroupRepository(api)
    }

    @After
    fun tearDown() {
        runCatching { server.shutdown() }
    }

    @Test
    fun getGroupsParsesGroupConversationsCorrectly() = runBlocking {
        val jsonResponse = """
        {
            "conversations": [
                {
                    "id": "conv-direct-1",
                    "type": "DIRECT",
                    "name": "Direct Chat",
                    "members": []
                },
                {
                    "id": "conv-group-1",
                    "type": "GROUP",
                    "name": "ChatFlow Dev Team",
                    "description": "Engineers discussion",
                    "avatarUrl": "http://cdn.test/avatar.png",
                    "ownerId": "user-owner-1",
                    "createdAt": "2026-11-20T10:00:00.000Z",
                    "members": [
                        {
                            "role": "OWNER",
                            "user": {
                                "id": "user-owner-1",
                                "username": "alice",
                                "displayName": "Alice Admin",
                                "avatarUrl": "http://cdn.test/alice.png",
                                "status": "ONLINE"
                            }
                        },
                        {
                            "role": "DEPUTY",
                            "user": {
                                "id": "user-deputy-1",
                                "username": "bob",
                                "displayName": "Bob Mod",
                                "avatarUrl": null,
                                "status": "OFFLINE"
                            }
                        }
                    ]
                }
            ]
        }
        """.trimIndent()

        server.enqueue(MockResponse().setResponseCode(200).setBody(jsonResponse))

        val groups = repository.getGroups()
        assertEquals(1, groups.size)
        val group = groups[0]
        assertEquals("conv-group-1", group.id)
        assertEquals("ChatFlow Dev Team", group.name)
        assertEquals("Engineers discussion", group.description)
        assertEquals("http://cdn.test/avatar.png", group.avatarUrl)
        assertEquals("user-owner-1", group.ownerId)
        assertEquals(2, group.members.size)

        val owner = group.members[0]
        assertEquals("user-owner-1", owner.userId)
        assertEquals("Alice Admin", owner.displayName)
        assertEquals(GroupRole.OWNER, owner.role)
        assertTrue(owner.isOnline)

        val deputy = group.members[1]
        assertEquals("user-deputy-1", deputy.userId)
        assertEquals("Bob Mod", deputy.displayName)
        assertEquals(GroupRole.DEPUTY, deputy.role)
        assertTrue(!deputy.isOnline)
    }

    @Test
    fun updateGroupSendsCorrectPayloadAndParsesResult() = runBlocking {
        val updatedJson = """
        {
            "group": {
                "id": "group-456",
                "name": "Updated Group Name",
                "description": "Updated Description",
                "avatarUrl": "http://cdn.test/new-avatar.png",
                "ownerId": "user-owner-1",
                "members": []
            }
        }
        """.trimIndent()

        server.enqueue(MockResponse().setResponseCode(200).setBody(updatedJson))

        val updated = repository.updateGroup(
            groupId = "group-456",
            name = "Updated Group Name",
            description = "Updated Description",
            avatarUrl = "http://cdn.test/new-avatar.png"
        )

        assertEquals("group-456", updated.id)
        assertEquals("Updated Group Name", updated.name)
        assertEquals("Updated Description", updated.description)
        assertEquals("http://cdn.test/new-avatar.png", updated.avatarUrl)

        val recordedRequest = server.takeRequest()
        assertEquals("PATCH", recordedRequest.method)
        assertEquals("/api/chat/groups/group-456", recordedRequest.path)
        assertTrue(recordedRequest.body.readUtf8().contains("Updated Group Name"))
    }

    @Test
    fun addAndRemoveMemberSendCorrectRequests() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(200).setBody("""{"success":true}"""))
        server.enqueue(MockResponse().setResponseCode(200).setBody("""{"success":true}"""))

        repository.addMember("group-789", "new-user-id")
        val addReq = server.takeRequest()
        assertEquals("POST", addReq.method)
        assertEquals("/api/chat/groups/group-789/members", addReq.path)
        assertTrue(addReq.body.readUtf8().contains("new-user-id"))

        repository.removeMember("group-789", "remove-user-id")
        val remReq = server.takeRequest()
        assertEquals("DELETE", remReq.method)
        assertEquals("/api/chat/groups/group-789/members/remove-user-id", remReq.path)
    }
}
