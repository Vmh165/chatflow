package com.chatflow.android.feature.social

import com.chatflow.android.data.backend.BackendApiClient
import com.chatflow.android.data.backend.BackendSocialRepository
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
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.concurrent.TimeUnit

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [37])
class BackendSocialViewModelTest {
    private lateinit var server: MockWebServer
    private lateinit var scope: CoroutineScope
    private lateinit var viewModel: BackendSocialViewModel

    @Before
    fun setUp() {
        server = MockWebServer().also { it.start() }
        scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val repository = BackendSocialRepository(BackendApiClient(server.url("/").toString(), { null }))
        viewModel = BackendSocialViewModel(repository, scope, searchDebounceMillis = 0)
    }

    @After
    fun tearDown() {
        viewModel.stop()
        scope.cancel()
        server.shutdown()
    }

    @Test
    fun initialRefreshLoadsRequestsAndFriendsFromBackend() = runBlocking {
        server.enqueue(json("""{"requests":[{"id":"7ab2bc46-31cc-419a-b088-ac4da4c31234","senderId":"8b2f48b1-33d4-4c71-a6b5-1019cce0f321","receiverId":"4a13f1b8-204a-4ec3-8bea-7e785ec7c431","status":"PENDING","createdAt":null,"updatedAt":null}]}"""))
        server.enqueue(json("""{"requests":[]}"""))
        server.enqueue(json("""{"friends":[{"id":"4a13f1b8-204a-4ec3-8bea-7e785ec7c431","username":"lina","displayName":"Lina","avatarUrl":null,"status":"OFFLINE","lastSeenAt":null}]}"""))
        viewModel.start()
        await { !viewModel.state.value.loading }

        assertEquals(1, viewModel.state.value.incoming.size)
        assertEquals("Lina", viewModel.state.value.friends.single().displayName)
        assertEquals("/api/friends/requests/incoming", server.takeRequest(5, TimeUnit.SECONDS)?.path)
        assertEquals("/api/friends/requests/outgoing", server.takeRequest(5, TimeUnit.SECONDS)?.path)
        assertEquals("/api/friends", server.takeRequest(5, TimeUnit.SECONDS)?.path)
    }

    @Test
    fun debouncedSearchAndSuccessfulActionRefreshLists() = runBlocking {
        server.enqueue(json("""{"requests":[]}"""))
        server.enqueue(json("""{"requests":[]}"""))
        server.enqueue(json("""{"friends":[]}"""))
        viewModel.start()
        await { !viewModel.state.value.loading }
        repeat(3) { server.takeRequest(5, TimeUnit.SECONDS) }

        server.enqueue(json("""{"users":[{"id":"4a13f1b8-204a-4ec3-8bea-7e785ec7c431","username":"lina","displayName":"Lina","avatarUrl":null,"status":"OFFLINE"}],"nextCursor":null}"""))
        viewModel.changeQuery("lina")
        await { !viewModel.state.value.searchLoading && viewModel.state.value.searchResults.isNotEmpty() }
        val search = server.takeRequest(5, TimeUnit.SECONDS)
        assertEquals("/api/users/search", search?.requestUrl?.encodedPath)
        assertEquals("lina", search?.requestUrl?.queryParameter("q"))
        assertEquals("4a13f1b8-204a-4ec3-8bea-7e785ec7c431", viewModel.state.value.searchResults.single().id)

        server.enqueue(json("""{"message":"Friend request sent","request":{"id":"7ab2bc46-31cc-419a-b088-ac4da4c31234","senderId":"8b2f48b1-33d4-4c71-a6b5-1019cce0f321","receiverId":"4a13f1b8-204a-4ec3-8bea-7e785ec7c431","status":"PENDING","createdAt":null,"updatedAt":null}}"""))
        server.enqueue(json("""{"requests":[]}"""))
        server.enqueue(json("""{"requests":[{"id":"7ab2bc46-31cc-419a-b088-ac4da4c31234","senderId":"8b2f48b1-33d4-4c71-a6b5-1019cce0f321","receiverId":"4a13f1b8-204a-4ec3-8bea-7e785ec7c431","status":"PENDING","createdAt":null,"updatedAt":null}]}"""))
        server.enqueue(json("""{"friends":[]}"""))
        viewModel.sendRequest("4a13f1b8-204a-4ec3-8bea-7e785ec7c431")
        await { viewModel.state.value.info != null && viewModel.state.value.busyIds.isEmpty() }
        val action = server.takeRequest(5, TimeUnit.SECONDS)
        assertEquals("POST", action?.method)
        assertEquals("/api/friends/requests", action?.path)
        assertEquals("/api/friends/requests/incoming", server.takeRequest(5, TimeUnit.SECONDS)?.path)
        assertEquals("/api/friends/requests/outgoing", server.takeRequest(5, TimeUnit.SECONDS)?.path)
        assertEquals("/api/friends", server.takeRequest(5, TimeUnit.SECONDS)?.path)
        assertTrue(viewModel.state.value.outgoing.isNotEmpty())
    }

    @Test
    fun authorizationAndRateLimitFailuresAreVisible() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(401).setBody("""{"code":"AUTH_REQUIRED"}"""))
        server.enqueue(json("""{"requests":[]}"""))
        server.enqueue(json("""{"friends":[]}"""))
        viewModel.start()
        await { !viewModel.state.value.loading }
        assertTrue(viewModel.state.value.error?.isNotBlank() == true)
        repeat(3) { server.takeRequest(5, TimeUnit.SECONDS) }

        server.enqueue(MockResponse().setResponseCode(429).setBody("""{"code":"RATE_LIMIT"}"""))
        viewModel.changeQuery("too-many")
        await { !viewModel.state.value.searchLoading && viewModel.state.value.searchError != null }
        assertTrue(viewModel.state.value.searchError?.isNotBlank() == true)
    }

    private suspend fun await(condition: () -> Boolean) = withTimeout(5_000) {
        while (!condition()) delay(10)
    }

    private fun json(body: String) = MockResponse().setResponseCode(200)
        .setHeader("Content-Type", "application/json")
        .setBody(body)
}
