package com.chatflow.android.feature.chat

import com.chatflow.android.domain.auth.ChatUser
import com.chatflow.android.domain.chat.ChatMessage
import com.chatflow.android.domain.chat.Conversation
import com.chatflow.android.domain.chat.ConversationRepository
import com.chatflow.android.domain.social.Friend
import com.chatflow.android.domain.social.FriendRequest
import com.chatflow.android.domain.social.PublicProfile
import com.chatflow.android.domain.social.SocialRepository
import com.chatflow.android.feature.social.SocialViewModel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AccountSessionViewModelTest {
    @Test
    fun chatListenersAreCancelledAndSameUidCanReceiveNewSnapshotsAfterRelogin() = runBlocking {
        val parentScope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val conversations = TrackingConversationRepository()
        val social = FakeSocialRepository()
        val userA = ChatUser("uid-a", "a@example.test", "Account A")
        val userB = ChatUser("uid-b", "b@example.test", "Account B")
        val vmA = ChatViewModel(userA, conversations, social, parentScope)
        val vmB = ChatViewModel(userB, conversations, social, parentScope)

        try {
            vmA.startListening()
            vmA.startListening()
            assertEquals(1, conversations.conversationStats("uid-a").active)
            assertEquals(1, conversations.conversationStats("uid-a").started)
            assertFalse(vmA.state.value.loading)

            conversations.publishConversation("uid-a", conversation("uid-a_uid-b", "old A summary"))
            assertEquals("old A summary", vmA.state.value.conversations.single().first.lastMessage)

            vmA.openExisting("uid-a_uid-b", profile(userB))
            assertTrue(vmA.state.value.loading)
            assertEquals(1, conversations.messageStats("uid-a_uid-b").active)

            vmA.stopListening()
            assertEquals(0, conversations.conversationStats("uid-a").active)
            assertEquals(0, conversations.messageStats("uid-a_uid-b").active)
            assertTrue(vmA.state.value.conversations.isEmpty())
            assertTrue(vmA.state.value.messages.isEmpty())
            assertNull(vmA.state.value.currentConversationId)
            assertFalse(vmA.state.value.loading)

            vmB.startListening()
            assertEquals(0, conversations.conversationStats("uid-a").active)
            assertEquals(1, conversations.conversationStats("uid-b").active)
            assertTrue(vmB.state.value.conversations.isEmpty())
            conversations.publishConversation("uid-b", conversation("uid-a_uid-b", "B summary"))
            assertEquals("B summary", vmB.state.value.conversations.single().first.lastMessage)
            vmB.stopListening()
            assertEquals(0, conversations.conversationStats("uid-b").active)
            assertTrue(vmB.state.value.conversations.isEmpty())

            // Reuse the same UID-keyed ViewModel after logout, as Compose's
            // Activity ViewModelStore does. startListening must create a new scope.
            vmA.startListening()
            vmA.startListening()
            assertEquals(2, conversations.conversationStats("uid-a").started)
            assertEquals(1, conversations.conversationStats("uid-a").active)
            assertTrue(vmA.state.value.conversations.isEmpty())
            assertFalse(vmA.state.value.loading)

            conversations.publishConversation("uid-a", conversation("uid-a_uid-b", "B-to-A summary"))
            assertEquals("B-to-A summary", vmA.state.value.conversations.single().first.lastMessage)

            vmA.openExisting("uid-a_uid-b", profile(userB))
            assertTrue(vmA.state.value.loading)
            conversations.publishMessages(
                "uid-a_uid-b",
                listOf(ChatMessage("reply", "uid-b", "Reply B to A", 2L)),
            )
            assertFalse(vmA.state.value.loading)
            assertEquals("Reply B to A", vmA.state.value.messages.single().text)
            assertEquals(1, conversations.messageStats("uid-a_uid-b").active)
        } finally {
            vmA.stopListening()
            vmB.stopListening()
            parentScope.cancel()
        }
    }

    @Test
    fun repeatedSameUidSessionsDoNotDuplicateListenersOrLeaveLoadingAfterCancellation() = runBlocking {
        val parentScope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val conversations = TrackingConversationRepository()
        val vm = ChatViewModel(
            ChatUser("uid-a", "a@example.test", "Account A"),
            conversations,
            FakeSocialRepository(),
            parentScope,
        )

        try {
            repeat(10) { session ->
                vm.startListening()
                vm.startListening()
                assertEquals(1, conversations.conversationStats("uid-a").active)
                assertEquals(session + 1, conversations.conversationStats("uid-a").started)

                vm.openExisting("uid-a_uid-b", profile(ChatUser("uid-b", "b@example.test", "Account B")))
                assertTrue(vm.state.value.loading)
                assertEquals(1, conversations.messageStats("uid-a_uid-b").active)

                vm.stopListening()
                assertEquals(0, conversations.conversationStats("uid-a").active)
                assertEquals(0, conversations.messageStats("uid-a_uid-b").active)
                assertFalse(vm.state.value.loading)
                assertTrue(vm.state.value.messages.isEmpty())
                assertNull(vm.state.value.currentConversationId)
            }
        } finally {
            vm.stopListening()
            parentScope.cancel()
        }
    }

    @Test
    fun socialRequestAndFriendListenersRestartForSameAndDifferentUids() = runBlocking {
        val parentScope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val repository = FakeSocialRepository()
        val userA = ChatUser("uid-a", "a@example.test", "Account A")
        val userB = ChatUser("uid-b", "b@example.test", "Account B")
        val vmA = SocialViewModel(userA, repository, parentScope)
        val vmB = SocialViewModel(userB, repository, parentScope)

        try {
            vmA.startListening()
            vmA.startListening()
            assertEquals(3, repository.activeListeners("uid-a"))
            assertEquals(3, repository.startedListeners("uid-a"))
            repository.publishIncoming("uid-a", request("request-a"))
            assertEquals("request-a", vmA.state.value.incoming.single().id)

            vmA.stopListening()
            assertEquals(0, repository.activeListeners("uid-a"))
            assertTrue(vmA.state.value.incoming.isEmpty())

            vmB.startListening()
            assertEquals(0, repository.activeListeners("uid-a"))
            assertEquals(3, repository.activeListeners("uid-b"))
            assertTrue(vmB.state.value.incoming.isEmpty())
            vmB.stopListening()
            assertEquals(0, repository.activeListeners("uid-b"))

            vmA.startListening()
            assertEquals(6, repository.startedListeners("uid-a"))
            assertEquals(3, repository.activeListeners("uid-a"))
            assertTrue(vmA.state.value.incoming.isEmpty())
            repository.publishIncoming("uid-a", request("request-after-relogin"))
            assertEquals("request-after-relogin", vmA.state.value.incoming.single().id)
        } finally {
            vmA.stopListening()
            vmB.stopListening()
            parentScope.cancel()
        }
    }

    @Test
    fun listenerErrorsEndLoadingAndAreExposedForRetry() = runBlocking {
        val parentScope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val conversations = TrackingConversationRepository()
        val vm = ChatViewModel(
            ChatUser("uid-a", "a@example.test", "Account A"),
            conversations,
            FakeSocialRepository(),
            parentScope,
        )

        try {
            conversations.failConversationsFor("uid-a")
            vm.startListening()
            assertFalse(vm.state.value.loading)
            assertNotNull(vm.state.value.error)
            assertEquals(0, conversations.conversationStats("uid-a").active)

            vm.stopListening()
            conversations.allowConversationsFor("uid-a")
            conversations.failMessagesFor("uid-a_uid-b")
            vm.startListening()
            vm.openExisting("uid-a_uid-b", profile(ChatUser("uid-b", "b@example.test", "Account B")))
            assertFalse(vm.state.value.loading)
            assertNotNull(vm.state.value.messageLoadError)
            assertNull(vm.state.value.error)
            assertEquals(0, conversations.messageStats("uid-a_uid-b").active)

            conversations.allowMessagesFor("uid-a_uid-b")
            vm.retryMessages()
            assertTrue(vm.state.value.loading)
            conversations.publishMessages("uid-a_uid-b", listOf(ChatMessage("recovered", "uid-b", "Recovered", 3L)))
            assertFalse(vm.state.value.loading)
            assertNull(vm.state.value.messageLoadError)
            assertEquals("Recovered", vm.state.value.messages.single().text)
        } finally {
            vm.stopListening()
            parentScope.cancel()
        }
    }

    @Test
    fun sendFailureIsSeparateFromRetryableMessageLoadFailure() = runBlocking {
        val parentScope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val conversations = TrackingConversationRepository()
        val vm = ChatViewModel(
            ChatUser("uid-a", "a@example.test", "Account A"),
            conversations,
            FakeSocialRepository(),
            parentScope,
        )

        try {
            vm.startListening()
            vm.openExisting("uid-a_uid-b", profile(ChatUser("uid-b", "b@example.test", "Account B")))
            conversations.failSends()
            vm.changeText("Hello")
            vm.send()

            assertFalse(vm.state.value.sending)
            assertNotNull(vm.state.value.error)
            assertNull(vm.state.value.messageLoadError)
            assertEquals("Hello", vm.state.value.text)
            val firstClientMessageId = conversations.sentMessageIds.single()
            assertNotNull(vm.state.value.pendingClientMessageId)
            assertEquals(firstClientMessageId, vm.state.value.pendingClientMessageId)

            conversations.allowSends()
            vm.send()
            assertEquals(firstClientMessageId, conversations.sentMessageIds.last())
            assertEquals("", vm.state.value.text)
            assertNull(vm.state.value.pendingClientMessageId)

            vm.changeText("Hello again")
            vm.send()
            assertTrue(conversations.sentMessageIds.last() != firstClientMessageId)
        } finally {
            vm.stopListening()
            parentScope.cancel()
        }
    }

    private class TrackingConversationRepository : ConversationRepository {
        private val conversations = mutableMapOf<String, MutableSharedFlow<List<Conversation>>>()
        private val messages = mutableMapOf<String, MutableSharedFlow<List<ChatMessage>>>()
        private val conversationStats = mutableMapOf<String, ListenerStats>()
        private val messageStats = mutableMapOf<String, ListenerStats>()
        private val conversationFailures = mutableSetOf<String>()
        private val messageFailures = mutableSetOf<String>()
        private var sendFailure: Exception? = null
        val sentMessageIds = mutableListOf<String>()

        override fun observeConversations(userId: String): Flow<List<Conversation>> = flow {
            val stats = conversationStats.getOrPut(userId) { ListenerStats() }
            stats.started++
            stats.active++
            try {
                check(userId !in conversationFailures) { "conversation listener failure" }
                emit(emptyList())
                events(conversations, userId).collect { emit(it) }
            } finally {
                stats.active--
                stats.stopped++
            }
        }

        override fun observeMessages(conversationId: String, limit: Long): Flow<List<ChatMessage>> = flow {
            val stats = messageStats.getOrPut(conversationId) { ListenerStats() }
            stats.started++
            stats.active++
            try {
                check(conversationId !in messageFailures) { "message listener failure" }
                events(messages, conversationId).collect { emit(it) }
            } finally {
                stats.active--
                stats.stopped++
            }
        }

        override suspend fun openDirectConversation(currentUid: String, friendUid: String): String = "${currentUid}_$friendUid"
        override suspend fun sendMessage(conversationId: String, senderUid: String, text: String, clientMessageId: String) {
            sentMessageIds += clientMessageId
            sendFailure?.let { throw it }
        }

        fun publishConversation(uid: String, conversation: Conversation) {
            events(conversations, uid).tryEmit(listOf(conversation))
        }

        fun publishMessages(conversationId: String, messages: List<ChatMessage>) {
            events(this.messages, conversationId).tryEmit(messages)
        }

        fun failConversationsFor(uid: String) { conversationFailures += uid }
        fun allowConversationsFor(uid: String) { conversationFailures -= uid }
        fun failMessagesFor(conversationId: String) { messageFailures += conversationId }
        fun allowMessagesFor(conversationId: String) { messageFailures -= conversationId }
        fun failSends() { sendFailure = IllegalStateException("message send failure") }
        fun allowSends() { sendFailure = null }

        fun conversationStats(uid: String): ListenerStats = conversationStats.getOrPut(uid) { ListenerStats() }
        fun messageStats(id: String): ListenerStats = messageStats.getOrPut(id) { ListenerStats() }

        private fun <T> events(
            map: MutableMap<String, MutableSharedFlow<T>>,
            key: String,
        ): MutableSharedFlow<T> = map.getOrPut(key) { MutableSharedFlow(extraBufferCapacity = 8) }
    }

    private class FakeSocialRepository : SocialRepository {
        private val incomingEvents = mutableMapOf<String, MutableSharedFlow<List<FriendRequest>>>()
        private val requestStats = mutableMapOf<Pair<String, Boolean>, ListenerStats>()
        private val friendStats = mutableMapOf<String, ListenerStats>()

        override suspend fun claimUsername(uid: String, username: String, displayName: String) = PublicProfile(uid, username, displayName)
        override suspend fun findByUsername(username: String): PublicProfile? = null
        override suspend fun getPublicProfile(uid: String): PublicProfile = profile(ChatUser(uid, "$uid@example.test", uid))

        override fun observeRequests(uid: String, outgoing: Boolean): Flow<List<FriendRequest>> = flow {
            val key = uid to outgoing
            val stats = requestStats.getOrPut(key) { ListenerStats() }
            stats.started++
            stats.active++
            try {
                emit(emptyList())
                if (!outgoing) events(incomingEvents, uid).collect { emit(it) }
                else kotlinx.coroutines.awaitCancellation()
            } finally {
                stats.active--
                stats.stopped++
            }
        }

        override fun observeFriends(uid: String): Flow<List<Friend>> = flow {
            val stats = friendStats.getOrPut(uid) { ListenerStats() }
            stats.started++
            stats.active++
            try {
                emit(emptyList())
                kotlinx.coroutines.awaitCancellation()
            } finally {
                stats.active--
                stats.stopped++
            }
        }

        override suspend fun sendRequest(fromUid: String, toUid: String) = Unit
        override suspend fun respondToRequest(request: FriendRequest, accept: Boolean) = Unit

        fun publishIncoming(uid: String, request: FriendRequest) {
            events(incomingEvents, uid).tryEmit(listOf(request))
        }

        fun activeListeners(uid: String): Int =
            requestStats.filterKeys { it.first == uid }.values.sumOf { it.active } + (friendStats[uid]?.active ?: 0)

        fun startedListeners(uid: String): Int =
            requestStats.filterKeys { it.first == uid }.values.sumOf { it.started } + (friendStats[uid]?.started ?: 0)

        private fun <T> events(map: MutableMap<String, MutableSharedFlow<T>>, key: String): MutableSharedFlow<T> =
            map.getOrPut(key) { MutableSharedFlow(extraBufferCapacity = 8) }
    }

    private data class ListenerStats(var active: Int = 0, var started: Int = 0, var stopped: Int = 0)

    private companion object {
        fun profile(user: ChatUser) = PublicProfile(user.uid, "user_${user.uid}", user.displayName)

        fun conversation(id: String, lastMessage: String) = Conversation(
            id = id,
            memberIds = listOf("uid-a", "uid-b"),
            createdAtEpochMillis = 1L,
            updatedAtEpochMillis = 2L,
            lastMessage = lastMessage,
            lastSenderId = "uid-b",
        )

        fun request(id: String) = FriendRequest(
            id = id,
            senderId = "uid-b",
            recipientId = "uid-a",
            status = "pending",
            createdAtEpochMillis = 1L,
        )
    }
}
