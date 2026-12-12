package com.chatflow.android.feature.profile

import com.chatflow.android.data.backend.BackendApiClient
import com.chatflow.android.data.backend.BackendProfileRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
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
import java.util.concurrent.TimeUnit

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [37])
class BackendProfileViewModelTest {
    private lateinit var server: MockWebServer
    private lateinit var scope: CoroutineScope
    private lateinit var viewModel: BackendProfileViewModel

    @Before
    fun setUp() {
        server = MockWebServer().also { it.start() }
        scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val api = BackendApiClient(server.url("/").toString(), { null })
        viewModel = BackendProfileViewModel(BackendProfileRepository(api), scope)
    }

    @After
    fun tearDown() {
        viewModel.stop()
        scope.cancel()
        server.shutdown()
    }

    @Test
    fun startLoadsOwnBackendProfile() = runBlocking {
        server.enqueue(profileResponse(displayName = "Linh", avatarUrl = "https://cdn.example.test/a.png"))
        viewModel.start()

        val request = server.takeRequest(5, TimeUnit.SECONDS)
        await { !viewModel.state.value.loading }

        assertEquals("GET", request?.method)
        assertEquals("/api/users/me", request?.path)
        assertEquals("8b2f48b1-33d4-4c71-a6b5-1019cce0f321", viewModel.state.value.profile?.id)
        assertEquals("Linh", viewModel.state.value.profile?.displayName)
        assertEquals("https://cdn.example.test/a.png", viewModel.state.value.profile?.avatarUrl)
        assertNull(viewModel.state.value.error)
    }

    @Test
    fun successfulSaveUpdatesProfileAndSendsEmptyBioAndPhoneToClearThem() = runBlocking {
        server.enqueue(profileResponse(displayName = "Linh", bio = "Old bio", phoneNumber = "123", avatarUrl = null))
        viewModel.start()
        server.takeRequest(5, TimeUnit.SECONDS)
        await { !viewModel.state.value.loading }

        server.enqueue(MockResponse().setResponseCode(200).setBody("{}"))
        server.enqueue(profileResponse(displayName = "Linh Nguyen", bio = "", phoneNumber = "", avatarUrl = null))
        viewModel.save("Linh Nguyen", "", "")
        val request = server.takeRequest(5, TimeUnit.SECONDS)
        val body = JSONObject(request!!.body.readUtf8())
        val reloadRequest = server.takeRequest(5, TimeUnit.SECONDS)
        await { !viewModel.state.value.saving }

        assertEquals("PATCH", request.method)
        assertEquals("/api/users/me", request.path)
        assertEquals("Linh Nguyen", body.getString("displayName"))
        assertEquals("", body.getString("bio"))
        assertEquals("", body.getString("phoneNumber"))
        assertFalse(body.has("avatarUrl"))
        assertEquals("GET", reloadRequest?.method)
        assertEquals("/api/users/me", reloadRequest?.path)
        assertEquals("Linh Nguyen", viewModel.state.value.profile?.displayName)
        assertEquals("", viewModel.state.value.profile?.bio)
        assertEquals("", viewModel.state.value.profile?.phoneNumber)
        assertTrue(viewModel.state.value.info?.contains("backend") == true)
        assertNull(viewModel.state.value.error)
    }

    @Test
    fun validationAndConflictNeverPublishSuccess() = runBlocking {
        server.enqueue(profileResponse(displayName = "Linh", avatarUrl = null))
        viewModel.start()
        server.takeRequest(5, TimeUnit.SECONDS)
        await { !viewModel.state.value.loading }

        viewModel.save("Linh", "", "")
        assertNull(viewModel.state.value.error)
        assertEquals("Hồ sơ không có thay đổi.", viewModel.state.value.info)
        assertEquals(1, server.requestCount)

        server.enqueue(MockResponse().setResponseCode(409).setBody("""{"code":"CONFLICT","message":"conflict"}"""))
        viewModel.save("Linh Updated", "", "")
        val request = server.takeRequest(5, TimeUnit.SECONDS)
        await { !viewModel.state.value.saving }

        assertEquals("PATCH", request?.method)
        assertTrue(viewModel.state.value.error?.isNotBlank() == true)
        assertNull(viewModel.state.value.info)
        assertEquals("Linh", viewModel.state.value.profile?.displayName)
    }

    private suspend fun await(condition: () -> Boolean) = withTimeout(5_000) {
        while (!condition()) delay(10)
    }

    private fun profileResponse(displayName: String, bio: String? = null, phoneNumber: String? = null, avatarUrl: String?): MockResponse {
        val avatar = avatarUrl?.let(JSONObject::quote) ?: "null"
        val bioJson = bio?.let(JSONObject::quote) ?: "null"
        val phoneJson = phoneNumber?.let(JSONObject::quote) ?: "null"
        return MockResponse().setResponseCode(200).setHeader("Content-Type", "application/json").setBody(
            """{"user":{"id":"8b2f48b1-33d4-4c71-a6b5-1019cce0f321","username":"linh","email":"linh@example.test","displayName":${JSONObject.quote(displayName)},"avatarUrl":$avatar,"bio":$bioJson,"phoneNumber":$phoneJson,"status":"OFFLINE","createdAt":null,"updatedAt":null}}""",
        )
    }
}
