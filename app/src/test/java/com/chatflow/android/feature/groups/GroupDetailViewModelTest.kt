package com.chatflow.android.feature.groups

import com.chatflow.android.data.backend.BackendApiClient
import com.chatflow.android.data.backend.BackendGroupRepository
import com.chatflow.android.domain.group.GroupChat
import com.chatflow.android.domain.group.GroupMember
import com.chatflow.android.domain.group.GroupRole
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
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
class GroupDetailViewModelTest {
    private lateinit var server: MockWebServer
    private lateinit var testScope: CoroutineScope
    private lateinit var groupRepository: BackendGroupRepository
    private lateinit var viewModel: GroupDetailViewModel

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
        testScope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val api = BackendApiClient(server.url("/").toString(), { "fake-token" })
        groupRepository = BackendGroupRepository(api)
        viewModel = GroupDetailViewModel(
            groupRepository = groupRepository,
            socialRepository = null,
            customScope = testScope
        )
    }

    @After
    fun tearDown() {
        testScope.cancel()
        runCatching { server.shutdown() }
    }

    private suspend fun await(condition: () -> Boolean) = withTimeout(5_000) {
        while (!condition()) delay(10)
    }

    @Test
    fun uiStateRoleAndPermissionChecks() {
        val ownerMember = GroupMember(userId = "user_owner", username = "owner", displayName = "Owner", role = GroupRole.OWNER)
        val deputyMember = GroupMember(userId = "user_deputy", username = "deputy", displayName = "Deputy", role = GroupRole.DEPUTY)
        val regularMember = GroupMember(userId = "user_regular", username = "regular", displayName = "Regular", role = GroupRole.MEMBER)

        val group = GroupChat(
            id = "grp_1",
            name = "Test Group",
            description = "Test Description",
            ownerId = "user_owner",
            members = listOf(ownerMember, deputyMember, regularMember)
        )

        val state = GroupDetailUiState(group = group)

        // Roles
        assertEquals(GroupRole.OWNER, state.currentUserRole("user_owner"))
        assertEquals(GroupRole.DEPUTY, state.currentUserRole("user_deputy"))
        assertEquals(GroupRole.MEMBER, state.currentUserRole("user_regular"))
        assertEquals(GroupRole.MEMBER, state.currentUserRole("unknown_user"))

        // Manage Members / Edit Group
        assertTrue(state.canManageMembers("user_owner"))
        assertTrue(state.canManageMembers("user_deputy"))
        assertFalse(state.canManageMembers("user_regular"))
        assertFalse(state.canManageMembers("unknown_user"))

        assertTrue(state.canEditGroup("user_owner"))
        assertTrue(state.canEditGroup("user_deputy"))
        assertFalse(state.canEditGroup("user_regular"))

        // Is Owner
        assertTrue(state.isOwner("user_owner"))
        assertFalse(state.isOwner("user_deputy"))
        assertFalse(state.isOwner("user_regular"))
    }

    @Test
    fun loadGroupSuccessSetsGroupInUiState() = runBlocking {
        val groupJson = """
        {
            "id": "grp_100",
            "name": "Design Team",
            "description": "Designers Chat",
            "ownerId": "user_1",
            "members": [
                {
                    "role": "OWNER",
                    "user": { "id": "user_1", "username": "u1", "displayName": "User One", "status": "ONLINE" }
                }
            ]
        }
        """.trimIndent()

        // getGroup makes GET /api/chat/groups/grp_100
        server.enqueue(MockResponse().setResponseCode(200).setBody(groupJson))

        viewModel.loadGroup("grp_100")
        await { !viewModel.uiState.value.isLoading }

        val state = viewModel.uiState.value
        assertFalse(state.isLoading)
        assertNull(state.error)
        assertNotNull(state.group)
        assertEquals("grp_100", state.group?.id)
        assertEquals("Design Team", state.group?.name)
        assertEquals(1, state.group?.members?.size)
    }

    @Test
    fun removeMemberUpdatesStateCorrectly() = runBlocking {
        val groupJson = """
        {
            "id": "grp_200",
            "name": "Alpha",
            "ownerId": "user_1",
            "members": [
                { "role": "OWNER", "user": { "id": "user_1", "username": "u1", "displayName": "User 1" } },
                { "role": "MEMBER", "user": { "id": "user_2", "username": "u2", "displayName": "User 2" } }
            ]
        }
        """.trimIndent()
        server.enqueue(MockResponse().setResponseCode(200).setBody(groupJson))
        viewModel.loadGroup("grp_200")
        await { !viewModel.uiState.value.isLoading }

        // DELETE /api/chat/groups/grp_200/members/user_2
        server.enqueue(MockResponse().setResponseCode(200).setBody("""{"success":true}"""))

        viewModel.removeMember("user_2")
        await { !viewModel.uiState.value.isActionRunning }

        val state = viewModel.uiState.value
        assertNotNull(state.group)
        assertEquals(1, state.group?.members?.size)
        assertEquals("user_1", state.group?.members?.get(0)?.userId)
        assertEquals("Đã xóa thành viên khỏi nhóm.", state.successNotice)
    }

    @Test
    fun updateMemberRoleUpdatesStateCorrectly() = runBlocking {
        val groupJson = """
        {
            "id": "grp_300",
            "name": "Beta",
            "ownerId": "user_1",
            "members": [
                { "role": "OWNER", "user": { "id": "user_1", "username": "u1", "displayName": "User 1" } },
                { "role": "MEMBER", "user": { "id": "user_2", "username": "u2", "displayName": "User 2" } }
            ]
        }
        """.trimIndent()
        server.enqueue(MockResponse().setResponseCode(200).setBody(groupJson))
        viewModel.loadGroup("grp_300")
        await { !viewModel.uiState.value.isLoading }

        // PATCH /api/chat/groups/grp_300/members/user_2/role
        server.enqueue(MockResponse().setResponseCode(200).setBody("""{"success":true}"""))

        viewModel.updateMemberRole("user_2", GroupRole.DEPUTY)
        await { !viewModel.uiState.value.isActionRunning }

        val state = viewModel.uiState.value
        assertNotNull(state.group)
        val updatedMember = state.group?.members?.firstOrNull { it.userId == "user_2" }
        assertEquals(GroupRole.DEPUTY, updatedMember?.role)
        assertEquals("Đã cập nhật vai trò thành công.", state.successNotice)
    }
}
