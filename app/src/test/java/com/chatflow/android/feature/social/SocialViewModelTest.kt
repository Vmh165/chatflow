package com.chatflow.android.feature.social

import com.chatflow.android.domain.auth.ChatUser
import com.chatflow.android.domain.social.Friend
import com.chatflow.android.domain.social.FriendRequest
import com.chatflow.android.domain.social.PublicProfile
import com.chatflow.android.domain.social.SocialRepository
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.yield
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [37])
class SocialViewModelTest {
    @Test
    fun typingDebouncesAndOnlySearchesTheLatestUsername() = runBlocking {
        val rig = Rig(debounceMillis = 60L)
        val expected = profile("peer-hanh")
        rig.repository.setSearchResult("hanh", expected)
        try {
            rig.vm.changeSearch("h")
            rig.vm.changeSearch("ha")
            rig.vm.changeSearch("hanh")

            assertTrue("typing should not immediately query the repository", rig.repository.searchedUsernames.isEmpty())
            awaitSearchCount(rig, 1)
            assertEquals(listOf("hanh"), rig.repository.searchedUsernames)
            assertEquals(expected, rig.vm.state.value.searchResult)
            assertFalse(rig.vm.state.value.searchLoading)
        } finally {
            rig.close()
        }
    }

    @Test
    fun clearingSearchWhileDebounceIsPendingDoesNotQueryOldUsername() = runBlocking {
        val rig = Rig(debounceMillis = 100L)
        try {
            rig.vm.changeSearch("hanh")
            rig.vm.changeSearch("")
            assertNull(rig.vm.state.value.searchResult)
            assertFalse(rig.vm.state.value.searchLoading)

            val observedCall = withTimeoutOrNull(250L) {
                while (rig.repository.searchedUsernames.isEmpty()) yield()
                true
            }
            assertNull("clearing input cancels its pending debounced lookup", observedCall)
            assertTrue(rig.repository.searchedUsernames.isEmpty())
        } finally {
            rig.close()
        }
    }

    @Test
    fun typingNewUsernameWhilePreviousLookupRunsKeepsNewestResult() = runBlocking {
        val rig = Rig(debounceMillis = 40L)
        val oldGate = rig.repository.enqueueSearchGate("hanh", ignoreCancellation = true)
        val newGate = rig.repository.enqueueSearchGate("hanh2")
        val newProfile = profile("peer-hanh2")
        try {
            rig.vm.changeSearch("hanh")
            awaitSearchCount(rig, 1)
            assertTrue(rig.vm.state.value.searchLoading)

            rig.vm.changeSearch("hanh2")
            awaitSearchCount(rig, 2)
            assertEquals(listOf("hanh", "hanh2"), rig.repository.searchedUsernames)

            newGate.complete(newProfile)
            assertEquals(newProfile, rig.vm.state.value.searchResult)
            oldGate.complete(profile("peer-hanh"))
            assertEquals("late result from an older input is ignored", newProfile, rig.vm.state.value.searchResult)
            assertFalse(rig.vm.state.value.searchLoading)
        } finally {
            oldGate.complete(profile("peer-hanh"))
            newGate.complete(newProfile)
            rig.close()
        }
    }

    @Test
    fun changingInputToTheSameValueDoesNotScheduleDuplicateLookup() = runBlocking {
        val rig = Rig(debounceMillis = 40L)
        try {
            rig.vm.changeSearch("missing")
            awaitSearchCount(rig, 1)
            assertEquals("missing username should have an empty result message", "Không tìm thấy tên người dùng này.", rig.vm.state.value.searchMessage)

            rig.vm.changeSearch("missing")
            assertEquals(listOf("missing"), rig.repository.searchedUsernames)
        } finally {
            rig.close()
        }
    }

    @Test
    fun explicitSearchRunsImmediatelyAndCancelsPendingDebouncedLookup() = runBlocking {
        val rig = Rig(debounceMillis = 100L)
        try {
            rig.vm.changeSearch("hanh")
            rig.vm.search()
            assertEquals(listOf("hanh"), rig.repository.searchedUsernames)

            val duplicate = withTimeoutOrNull(250L) {
                while (rig.repository.searchedUsernames.size == 1) yield()
                true
            }
            assertNull("the pending timer must not repeat an explicit search", duplicate)
            assertEquals(listOf("hanh"), rig.repository.searchedUsernames)
        } finally {
            rig.close()
        }
    }

    @Test
    fun initialAndChangedSnapshotsUpdateIncomingOutgoingAndFriends() = runBlocking {
        val rig = Rig()
        try {
            assertTrue(rig.vm.state.value.incomingLoading)
            assertTrue(rig.vm.state.value.incoming.isEmpty())
            assertTrue(rig.vm.state.value.outgoing.isEmpty())
            assertTrue(rig.vm.state.value.friends.isEmpty())

            val incoming = request("incoming-1", sender = "sender-1")
            rig.repository.publishIncoming(emptyList())
            assertFalse(rig.vm.state.value.incomingLoading)
            assertTrue(rig.vm.state.value.incoming.isEmpty())
            assertNull(rig.vm.state.value.incomingError)

            rig.repository.publishIncoming(listOf(incoming))
            assertEquals(listOf(incoming), rig.vm.state.value.incoming)
            assertEquals("sender-1", rig.vm.state.value.requestProfiles["sender-1"]?.uid)

            val outgoing = request("outgoing-1", recipient = "recipient-1")
            rig.repository.publishOutgoing(listOf(outgoing))
            assertEquals(listOf(outgoing), rig.vm.state.value.outgoing)
            assertEquals("recipient-1", rig.vm.state.value.requestProfiles["recipient-1"]?.uid)

            rig.repository.publishFriends(listOf(Friend("friend-1", 10L)))
            assertEquals(Friend("friend-1", 10L), rig.vm.state.value.friends.single().first)
            assertEquals("friend-1", rig.vm.state.value.friends.single().second?.uid)

            rig.repository.publishIncoming(emptyList())
            rig.repository.publishOutgoing(emptyList())
            rig.repository.publishFriends(emptyList())
            assertTrue(rig.vm.state.value.incoming.isEmpty())
            assertTrue(rig.vm.state.value.outgoing.isEmpty())
            assertTrue(rig.vm.state.value.friends.isEmpty())
        } finally {
            rig.close()
        }
    }

    @Test
    fun outgoingLoadingTracksTheFirstSnapshot() = runBlocking {
        val rig = Rig()
        try {
            assertTrue(rig.vm.state.value.outgoing.isEmpty())
            assertTrue(rig.vm.state.value.outgoingLoading)
            assertNull(rig.vm.state.value.outgoingError)
            rig.repository.publishOutgoing(emptyList())
            assertTrue(rig.vm.state.value.outgoing.isEmpty())
            assertFalse(rig.vm.state.value.outgoingLoading)
            assertNull(rig.vm.state.value.outgoingError)
            assertTrue(rig.vm.state.value.incomingLoading)
        } finally {
            rig.close()
        }
    }

    @Test
    fun incomingListenerFailureIsReportedAndEndsThatCollector() = runBlocking {
        val rig = Rig()
        try {
            val error = IllegalStateException("incoming listener failed")
            rig.repository.failIncoming(error)

            assertFalse(rig.vm.state.value.incomingLoading)
            assertNotNull(rig.vm.state.value.incomingError)
            assertEquals(0, rig.repository.activeRequestListeners(USER.uid, outgoing = false))
            assertEquals(1, rig.repository.startedRequestListeners(USER.uid, outgoing = false))

            // startListening is idempotent while the account scope is active; the completed
            // listener is not restarted by calling it again.
            rig.vm.startListening()
            assertEquals(1, rig.repository.startedRequestListeners(USER.uid, outgoing = false))
        } finally {
            rig.close()
        }
    }

    @Test
    fun outgoingListenerFailureIsReportedAndEndsThatCollector() = runBlocking {
        val rig = Rig()
        try {
            rig.repository.failOutgoing(IllegalStateException("outgoing listener failed"))

            assertFalse(rig.vm.state.value.outgoingLoading)
            assertNotNull(rig.vm.state.value.outgoingError)
            assertNotNull(rig.vm.state.value.error)
            assertEquals(0, rig.repository.activeRequestListeners(USER.uid, outgoing = true))
            assertEquals(1, rig.repository.startedRequestListeners(USER.uid, outgoing = true))
        } finally {
            rig.close()
        }
    }

    @Test
    fun incomingListenerCanRetryIndependentlyAndRepeatedRetryDoesNotDuplicateIt() = runBlocking {
        val rig = Rig()
        try {
            rig.repository.failIncoming(IllegalStateException("incoming listener failed"))
            assertNotNull(rig.vm.state.value.incomingError)
            val outgoingStarts = rig.repository.startedRequestListeners(USER.uid, outgoing = true)
            val friendStarts = rig.repository.startedFriendListeners(USER.uid)

            rig.vm.retryIncomingListener()
            assertTrue(rig.vm.state.value.incomingLoading)
            assertTrue(rig.vm.state.value.incomingRetrying)
            assertNull(rig.vm.state.value.incomingError)
            assertEquals(2, rig.repository.startedRequestListeners(USER.uid, outgoing = false))
            assertEquals(1, rig.repository.activeRequestListeners(USER.uid, outgoing = false))
            rig.vm.retryIncomingListener()
            assertEquals("an active retry is not duplicated", 2, rig.repository.startedRequestListeners(USER.uid, outgoing = false))
            assertEquals(outgoingStarts, rig.repository.startedRequestListeners(USER.uid, outgoing = true))
            assertEquals(friendStarts, rig.repository.startedFriendListeners(USER.uid))

            val recovered = request("incoming-recovered")
            rig.repository.publishIncomingOnStream(USER.uid, streamIndex = 0, requests = listOf(request("stale-before-retry")))
            assertTrue("old listener snapshot must not update state", rig.vm.state.value.incoming.isEmpty())
            assertTrue(rig.vm.state.value.incomingLoading)
            rig.repository.publishIncoming(listOf(recovered))
            assertFalse(rig.vm.state.value.incomingLoading)
            assertFalse(rig.vm.state.value.incomingRetrying)
            assertNull(rig.vm.state.value.incomingError)
            assertEquals(listOf(recovered), rig.vm.state.value.incoming)
        } finally {
            rig.close()
        }
    }

    @Test
    fun outgoingAndFriendsListenersRetrySeparatelyAndPreserveTheirExistingData() = runBlocking {
        val rig = Rig()
        try {
            val oldOutgoing = request("outgoing-old", recipient = "peer-old")
            rig.repository.publishOutgoing(listOf(oldOutgoing))
            val oldFriend = Friend("friend-old", 1L)
            rig.repository.publishFriends(listOf(oldFriend))

            rig.repository.failOutgoing(IllegalStateException("outgoing listener failed"))
            assertEquals(listOf(oldOutgoing), rig.vm.state.value.outgoing)
            assertFalse(rig.vm.state.value.outgoingLoading)
            assertNotNull(rig.vm.state.value.outgoingError)

            val incomingStarts = rig.repository.startedRequestListeners(USER.uid, outgoing = false)
            val friendsStarts = rig.repository.startedFriendListeners(USER.uid)
            rig.vm.retryOutgoingListener()
            assertTrue(rig.vm.state.value.outgoingLoading)
            assertTrue(rig.vm.state.value.outgoingRetrying)
            assertNull(rig.vm.state.value.outgoingError)
            assertEquals(listOf(oldOutgoing), rig.vm.state.value.outgoing)
            assertEquals(2, rig.repository.startedRequestListeners(USER.uid, outgoing = true))
            assertEquals(incomingStarts, rig.repository.startedRequestListeners(USER.uid, outgoing = false))
            assertEquals(friendsStarts, rig.repository.startedFriendListeners(USER.uid))

            val newOutgoing = request("outgoing-new", recipient = "peer-new")
            rig.repository.publishOutgoing(listOf(newOutgoing))
            assertEquals(listOf(newOutgoing), rig.vm.state.value.outgoing)
            assertFalse(rig.vm.state.value.outgoingLoading)
            assertFalse(rig.vm.state.value.outgoingRetrying)
            assertNull(rig.vm.state.value.outgoingError)

            rig.repository.failFriends(IllegalStateException("friends listener failed"))
            assertEquals(listOf(oldFriend), rig.vm.state.value.friends.map { it.first })
            assertFalse(rig.vm.state.value.friendsLoading)
            assertNotNull(rig.vm.state.value.friendsError)
            val requestStartsBeforeFriendsRetry = rig.repository.startedRequestListeners(USER.uid, outgoing = true)
            rig.vm.retryFriendsListener()
            assertTrue(rig.vm.state.value.friendsLoading)
            assertTrue(rig.vm.state.value.friendsRetrying)
            assertNull(rig.vm.state.value.friendsError)
            assertEquals(listOf(oldFriend), rig.vm.state.value.friends.map { it.first })
            assertEquals(requestStartsBeforeFriendsRetry, rig.repository.startedRequestListeners(USER.uid, outgoing = true))

            val newFriend = Friend("friend-new", 2L)
            rig.repository.publishFriends(listOf(newFriend))
            assertEquals(listOf(newFriend), rig.vm.state.value.friends.map { it.first })
            assertFalse(rig.vm.state.value.friendsLoading)
            assertFalse(rig.vm.state.value.friendsRetrying)
            assertNull(rig.vm.state.value.friendsError)
        } finally {
            rig.close()
        }
    }

    @Test
    fun listenerRetryCanFailAgainAndKeepsErrorAndLoadingConsistent() = runBlocking {
        val rig = Rig()
        try {
            rig.repository.failIncoming(IllegalStateException("initial failure"))
            rig.vm.retryIncomingListener()
            rig.repository.failIncoming(IllegalStateException("retry failure"))

            assertEquals(2, rig.repository.startedRequestListeners(USER.uid, outgoing = false))
            assertEquals(0, rig.repository.activeRequestListeners(USER.uid, outgoing = false))
            assertFalse(rig.vm.state.value.incomingLoading)
            assertFalse(rig.vm.state.value.incomingRetrying)
            assertEquals("retry failure", rig.vm.state.value.incomingError)
        } finally {
            rig.close()
        }
    }

    @Test
    fun stopDuringRetryResetsStateAndPreventsOldUidSnapshotsFromPublishing() = runBlocking {
        val repository = ControlledSocialRepository()
        val parentScope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val userA = ChatUser("uid-a", "a@example.test", "Account A")
        val userB = ChatUser("uid-b", "b@example.test", "Account B")
        val vmA = SocialViewModel(userA, repository, parentScope)
        val vmB = SocialViewModel(userB, repository, parentScope)
        try {
            vmA.startListening()
            vmB.startListening()
            repository.failIncomingFor(userA.uid, IllegalStateException("listener failed"))
            vmA.retryIncomingListener()
            assertEquals(1, repository.activeRequestListeners(userA.uid, outgoing = false))

            vmA.stopListening()
            assertEquals(0, repository.activeRequestListeners(userA.uid, outgoing = false))
            assertTrue(vmA.state.value.incoming.isEmpty())
            repository.publishIncomingOnStream(userA.uid, streamIndex = 1, requests = listOf(request("stale-user-a", recipient = userA.uid)))
            repository.publishIncomingFor(userB.uid, listOf(request("user-b", recipient = userB.uid)))

            assertTrue("stopped VM state stays cleared", vmA.state.value.incoming.isEmpty())
            assertEquals("user-b", vmB.state.value.incoming.single().id)
            assertEquals(1, repository.activeRequestListeners(userB.uid, outgoing = false))
        } finally {
            vmA.stopListening()
            vmB.stopListening()
            parentScope.cancel()
        }
    }

    @Test
    fun cancelledListenerCannotPublishProfileResultAfterStop() = runBlocking {
        val repository = ControlledSocialRepository()
        val profileGate = repository.enqueueNonCancellableProfileGate("sender-delayed")
        val rig = Rig(repository)
        try {
            repository.publishIncoming(listOf(request("delayed-profile", sender = "sender-delayed")))
            assertEquals(listOf("delayed-profile"), rig.vm.state.value.incoming.map { it.id })

            rig.vm.stopListening()
            assertTrue(rig.vm.state.value.incoming.isEmpty())
            profileGate.complete(profile("sender-delayed"))

            assertTrue("obsolete profile completion must not repopulate state", rig.vm.state.value.requestProfiles.isEmpty())
            assertTrue(rig.uncaught.isEmpty())
        } finally {
            profileGate.complete(profile("sender-delayed"))
            rig.close()
        }
    }

    @Test
    fun olderSearchResultFinishingLastCannotReplaceNewerResult() = runBlocking {
        val rig = Rig()
        val oldGate = rig.repository.enqueueSearchGate("hanh", ignoreCancellation = true)
        val newGate = rig.repository.enqueueSearchGate("hanh2")
        try {
            rig.vm.changeSearch("hanh")
            rig.vm.search()
            assertTrue(rig.vm.state.value.searchLoading)

            rig.vm.changeSearch("hanh2")
            assertFalse(rig.vm.state.value.searchLoading)
            rig.vm.search()
            assertTrue(rig.vm.state.value.searchLoading)
            assertEquals(listOf("hanh", "hanh2"), rig.repository.searchedUsernames)

            val newProfile = profile("peer-hanh2")
            newGate.complete(newProfile)
            assertEquals(newProfile, rig.vm.state.value.searchResult)
            assertFalse(rig.vm.state.value.searchLoading)

            oldGate.complete(profile("peer-hanh"))
            assertEquals("late old result is ignored", newProfile, rig.vm.state.value.searchResult)
            assertNull(rig.vm.state.value.error)
            assertFalse(rig.vm.state.value.searchLoading)
        } finally {
            oldGate.complete(profile("peer-hanh"))
            newGate.complete(profile("peer-hanh2"))
            rig.close()
        }
    }

    @Test
    fun olderSearchFailureFinishingLastCannotReplaceNewerSearchState() = runBlocking {
        val rig = Rig()
        val oldGate = rig.repository.enqueueSearchGate("hanh", ignoreCancellation = true)
        val newGate = rig.repository.enqueueSearchGate("hanh2")
        try {
            rig.vm.changeSearch("hanh")
            rig.vm.search()
            rig.vm.changeSearch("hanh2")
            rig.vm.search()
            val newProfile = profile("peer-hanh2")
            newGate.complete(newProfile)
            assertEquals(newProfile, rig.vm.state.value.searchResult)

            oldGate.completeExceptionally(IllegalStateException("old search failed"))
            assertEquals(newProfile, rig.vm.state.value.searchResult)
            assertNull("old failure must not overwrite current error", rig.vm.state.value.error)
            assertFalse(rig.vm.state.value.searchLoading)
        } finally {
            oldGate.complete(profile("peer-hanh"))
            newGate.complete(profile("peer-hanh2"))
            rig.close()
        }
    }

    @Test
    fun latestSearchFailureIsReportedAndFinishesLoading() = runBlocking {
        val rig = Rig()
        val gate = rig.repository.enqueueSearchGate("current")
        try {
            rig.vm.changeSearch("current")
            rig.vm.search()
            assertTrue(rig.vm.state.value.searchLoading)

            gate.completeExceptionally(IllegalStateException("current search failed"))
            assertEquals("current search failed", rig.vm.state.value.error)
            assertNull(rig.vm.state.value.searchResult)
            assertFalse(rig.vm.state.value.searchLoading)
            assertFalse(rig.vm.state.value.busy)
        } finally {
            gate.complete(profile("unused"))
            rig.close()
        }
    }

    @Test
    fun clearingQueryCancelsAndInvalidatesPendingSearch() = runBlocking {
        val rig = Rig()
        val gate = rig.repository.enqueueSearchGate("hanh", ignoreCancellation = true)
        try {
            rig.vm.changeSearch("hanh")
            rig.vm.search()
            assertTrue(rig.vm.state.value.searchLoading)

            rig.vm.changeSearch("")
            assertEquals("", rig.vm.state.value.searchText)
            assertNull(rig.vm.state.value.searchResult)
            assertNull(rig.vm.state.value.searchMessage)
            assertNull(rig.vm.state.value.error)
            assertFalse(rig.vm.state.value.searchLoading)
            assertFalse(rig.vm.state.value.busy)

            gate.complete(profile("peer-hanh"))
            assertNull("late result after clearing is ignored", rig.vm.state.value.searchResult)
            assertNull(rig.vm.state.value.error)
            assertFalse(rig.vm.state.value.searchLoading)
        } finally {
            gate.complete(profile("peer-hanh"))
            rig.close()
        }
    }

    @Test
    fun onlyLatestOfSeveralSearchesControlsResultAndLoading() = runBlocking {
        val rig = Rig()
        val first = rig.repository.enqueueSearchGate("first", ignoreCancellation = true)
        val second = rig.repository.enqueueSearchGate("second", ignoreCancellation = true)
        val third = rig.repository.enqueueSearchGate("third")
        try {
            rig.vm.changeSearch("first")
            rig.vm.search()
            rig.vm.changeSearch("second")
            rig.vm.search()
            rig.vm.changeSearch("third")
            rig.vm.search()
            assertTrue(rig.vm.state.value.searchLoading)
            assertTrue(rig.vm.state.value.busy)

            first.complete(profile("first-result"))
            second.completeExceptionally(IllegalStateException("second failed late"))
            assertTrue("stale completions cannot end current loading", rig.vm.state.value.searchLoading)
            assertTrue(rig.vm.state.value.busy)
            assertNull(rig.vm.state.value.searchResult)
            assertNull(rig.vm.state.value.error)

            val finalProfile = profile("third-result")
            third.complete(finalProfile)
            assertEquals(finalProfile, rig.vm.state.value.searchResult)
            assertFalse(rig.vm.state.value.searchLoading)
            assertFalse(rig.vm.state.value.busy)
        } finally {
            first.complete(profile("first-result"))
            second.complete(profile("second-result"))
            third.complete(profile("third-result"))
            rig.close()
        }
    }

    @Test
    fun searchPassesRawUsernameForRepositoryNormalizationAndFiltersCurrentUser() = runBlocking {
        val rig = Rig()
        try {
            val peer = profile("peer-normalized")
            rig.repository.setSearchResult("hanh", peer)
            rig.vm.changeSearch("  @HaNh ")
            rig.vm.search()
            assertEquals(listOf("  @HaNh "), rig.repository.searchedUsernames)
            assertEquals(peer, rig.vm.state.value.searchResult)
            assertNull(rig.vm.state.value.searchMessage)

            val searchedCount = rig.repository.searchedUsernames.size
            val ownUsername = rig.vm.state.value.ownProfile!!.username
            rig.vm.changeSearch("  @${ownUsername.uppercase()} ")
            rig.vm.search()
            assertEquals("searching the current username should not call the repository", searchedCount, rig.repository.searchedUsernames.size)
            assertNull(rig.vm.state.value.searchResult)
            assertNotNull(rig.vm.state.value.searchMessage)
        } finally {
            rig.close()
        }
    }

    @Test
    fun friendsListenerFailureIsReportedAndEndsThatCollector() = runBlocking {
        val rig = Rig()
        try {
            rig.repository.failFriends(IllegalStateException("friends listener failed"))

            assertNotNull(rig.vm.state.value.error)
            assertEquals(0, rig.repository.activeFriendListeners(USER.uid))
            assertEquals(1, rig.repository.startedFriendListeners(USER.uid))
        } finally {
            rig.close()
        }
    }

    @Test
    fun ownProfileLoadsAndPublishesUsername() = runBlocking {
        val rig = Rig()
        try {
            assertEquals(USER.uid, rig.vm.state.value.ownProfile?.uid)
            assertEquals("user_${USER.uid}", rig.vm.state.value.username)
        } finally {
            rig.close()
        }
    }

    @Test
    fun ownProfileFailureIsExposedInState() = runBlocking {
        val repository = ControlledSocialRepository().apply {
            failNextProfile(USER.uid, IllegalStateException("own profile failed"))
        }
        val rig = Rig(repository)
        try {
            assertNotNull(rig.vm.state.value.error)
        } finally {
            rig.close()
        }
    }

    @Test
    fun requestProfileFailureIsReportedAndLaterIncomingSnapshotIsHandled() = runBlocking {
        val repository = ControlledSocialRepository().apply {
            failNextProfile("sender-1", IllegalStateException("sender profile failed"))
        }
        val rig = Rig(repository)
        try {
            repository.publishIncoming(listOf(request("incoming-1", sender = "sender-1")))

            assertFalse("profile failure must end incoming loading", rig.vm.state.value.incomingLoading)
            assertNotNull("profile failure should be exposed in state", rig.vm.state.value.incomingError ?: rig.vm.state.value.error)
            assertEquals(1, repository.activeRequestListeners(USER.uid, outgoing = false))

            val nextRequest = request("incoming-2", sender = "sender-1")
            repository.publishIncoming(listOf(nextRequest))
            assertEquals(listOf(nextRequest), rig.vm.state.value.incoming)
            assertNull(rig.vm.state.value.incomingError)
            assertEquals("sender-1", rig.vm.state.value.requestProfiles["sender-1"]?.uid)
            assertTrue("profile load errors should be handled by the ViewModel", rig.uncaught.isEmpty())
        } finally {
            rig.close()
        }
    }

    @Test
    fun outgoingRecipientProfileFailureKeepsSnapshotAndCollectorHandlesNextSnapshot() = runBlocking {
        val repository = ControlledSocialRepository().apply {
            failNextProfile("recipient-1", IllegalStateException("recipient profile failed"))
        }
        val rig = Rig(repository)
        try {
            val firstRequest = request("outgoing-1", recipient = "recipient-1")
            repository.publishOutgoing(listOf(firstRequest))

            assertEquals(listOf(firstRequest), rig.vm.state.value.outgoing)
            assertFalse("first outgoing snapshot ends initial loading", rig.vm.state.value.outgoingLoading)
            assertNotNull("recipient profile failure is exposed", rig.vm.state.value.outgoingError)
            assertEquals(rig.vm.state.value.outgoingError, rig.vm.state.value.error)
            assertEquals(1, repository.activeRequestListeners(USER.uid, outgoing = true))
            assertTrue("profile error must not escape the collector", rig.uncaught.isEmpty())

            val nextRequest = request("outgoing-2", recipient = "recipient-1")
            repository.publishOutgoing(listOf(nextRequest))

            assertEquals(listOf(nextRequest), rig.vm.state.value.outgoing)
            assertFalse(rig.vm.state.value.outgoingLoading)
            assertNull("a successful later snapshot clears the prior outgoing error", rig.vm.state.value.outgoingError)
            assertNull(rig.vm.state.value.error)
            assertEquals("recipient-1", rig.vm.state.value.requestProfiles["recipient-1"]?.uid)
            assertEquals(1, repository.activeRequestListeners(USER.uid, outgoing = true))
            assertTrue(rig.uncaught.isEmpty())
        } finally {
            rig.close()
        }
    }

    @Test
    fun sendRequestSuccessSetsInfoAndFinishesBusyState() = runBlocking {
        val rig = Rig()
        val gate = rig.repository.enqueueSendGate(USER.uid, "peer-1")
        try {
            rig.vm.sendRequest(profile("peer-1"))
            assertTrue(rig.vm.state.value.busy)
            assertEquals(listOf(USER.uid to "peer-1"), rig.repository.sendCalls)

            gate.complete(Unit)
            assertFalse(rig.vm.state.value.busy)
            assertNotNull(rig.vm.state.value.info)
            assertNull(rig.vm.state.value.error)
        } finally {
            gate.complete(Unit)
            rig.close()
        }
    }

    @Test
    fun sendRequestFailureSetsErrorAndFinishesBusyState() = runBlocking {
        val rig = Rig()
        rig.repository.failNextSend(USER.uid, "peer-1", IllegalStateException("send failed"))
        try {
            rig.vm.sendRequest(profile("peer-1"))

            assertFalse(rig.vm.state.value.busy)
            assertEquals("send failed", rig.vm.state.value.error)
            assertNull(rig.vm.state.value.info)
        } finally {
            rig.close()
        }
    }

    @Test
    fun repeatedSequentialSendsAreDelegatedToRepository() = runBlocking {
        val rig = Rig()
        try {
            rig.vm.sendRequest(profile("peer-1"))
            rig.vm.sendRequest(profile("peer-1"))

            assertEquals(listOf(USER.uid to "peer-1", USER.uid to "peer-1"), rig.repository.sendCalls)
            assertNotNull(rig.vm.state.value.info)
            assertFalse(rig.vm.state.value.busy)
        } finally {
            rig.close()
        }
    }

    @Test
    fun overlappingSendsKeepBusyUntilBothOperationsFinish() = runBlocking {
        val rig = Rig()
        val first = rig.repository.enqueueSendGate(USER.uid, "peer-1")
        val second = rig.repository.enqueueSendGate(USER.uid, "peer-1")
        try {
            rig.vm.sendRequest(profile("peer-1"))
            rig.vm.sendRequest(profile("peer-1"))
            assertEquals(2, rig.repository.sendCalls.size)

            first.complete(Unit)
            val busyWhileSecondIsPending = rig.vm.state.value.busy
            second.complete(Unit)
            val busyAfterBothFinish = rig.vm.state.value.busy

            assertTrue("busy should remain true while a send is still pending", busyWhileSecondIsPending)
            assertFalse(busyAfterBothFinish)
        } finally {
            first.complete(Unit)
            second.complete(Unit)
            rig.close()
        }
    }

    @Test
    fun overlappingSendSuccessAndFailureKeepBusyUntilBothFinish() = runBlocking {
        val rig = Rig()
        val successful = rig.repository.enqueueSendGate(USER.uid, "peer-1")
        val failed = rig.repository.enqueueSendFailureGate(
            USER.uid,
            "peer-1",
            IllegalStateException("second send failed"),
        )
        try {
            rig.vm.sendRequest(profile("peer-1"))
            rig.vm.sendRequest(profile("peer-1"))
            assertTrue(rig.vm.state.value.busy)

            failed.complete(Unit)
            assertTrue("successful send is still pending", rig.vm.state.value.busy)
            assertEquals("second send failed", rig.vm.state.value.error)

            successful.complete(Unit)
            assertFalse(rig.vm.state.value.busy)
        } finally {
            successful.complete(Unit)
            failed.complete(Unit)
            rig.close()
        }
    }

    @Test
    fun acceptSuccessSetsInfoAndFinishesBusyState() = runBlocking {
        val rig = Rig()
        val request = request("request-1")
        val gate = rig.repository.enqueueRespondGate(request, accept = true)
        try {
            rig.vm.respond(request, accept = true)
            assertTrue(rig.vm.state.value.busy)
            gate.complete(Unit)

            assertFalse(rig.vm.state.value.busy)
            assertNotNull(rig.vm.state.value.info)
            assertNull(rig.vm.state.value.error)
            assertEquals(listOf(request.id to true), rig.repository.respondCalls)
        } finally {
            gate.complete(Unit)
            rig.close()
        }
    }

    @Test
    fun acceptFailureSetsErrorAndFinishesBusyState() = runBlocking {
        val rig = Rig()
        val request = request("request-1")
        rig.repository.failNextRespond(request, accept = true, IllegalStateException("accept failed"))
        try {
            rig.vm.respond(request, accept = true)

            assertFalse(rig.vm.state.value.busy)
            assertEquals("accept failed", rig.vm.state.value.error)
            assertNull(rig.vm.state.value.info)
        } finally {
            rig.close()
        }
    }

    @Test
    fun rejectSuccessSetsInfoAndFinishesBusyState() = runBlocking {
        val rig = Rig()
        val request = request("request-1")
        val gate = rig.repository.enqueueRespondGate(request, accept = false)
        try {
            rig.vm.respond(request, accept = false)
            assertTrue(rig.vm.state.value.busy)
            gate.complete(Unit)

            assertFalse(rig.vm.state.value.busy)
            assertNotNull(rig.vm.state.value.info)
            assertNull(rig.vm.state.value.error)
            assertEquals(listOf(request.id to false), rig.repository.respondCalls)
        } finally {
            gate.complete(Unit)
            rig.close()
        }
    }

    @Test
    fun rejectFailureSetsErrorAndFinishesBusyState() = runBlocking {
        val rig = Rig()
        val request = request("request-1")
        rig.repository.failNextRespond(request, accept = false, IllegalStateException("reject failed"))
        try {
            rig.vm.respond(request, accept = false)

            assertFalse(rig.vm.state.value.busy)
            assertEquals("reject failed", rig.vm.state.value.error)
            assertNull(rig.vm.state.value.info)
        } finally {
            rig.close()
        }
    }

    @Test
    fun friendActionsPublishSingleDestinationSpecificNoticesAndCanBeConsumed() = runBlocking {
        val rig = Rig()
        val collectorScope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val notices = mutableListOf<SocialActionNotice>()
        val collector = collectorScope.launch { rig.vm.actionNotices.collect { notices += it } }
        val incoming = request("request-notice")
        try {
            rig.vm.sendRequest(profile("peer-1"))
            assertEquals(SocialActionDestination.SEARCH, notices.last().destination)
            assertFalse(notices.last().isError)
            assertNotNull(rig.vm.state.value.info)
            rig.vm.consumeActionNotice(notices.last().id)
            assertNull(rig.vm.state.value.info)

            rig.repository.failNextSend(USER.uid, "peer-1", IllegalStateException("send failed"))
            rig.vm.sendRequest(profile("peer-1"))
            assertEquals(SocialActionDestination.SEARCH, notices.last().destination)
            assertTrue(notices.last().isError)
            assertEquals("send failed", rig.vm.state.value.error)
            rig.vm.consumeActionNotice(notices.last().id)
            assertNull(rig.vm.state.value.error)

            rig.vm.respond(incoming, accept = true)
            assertEquals(SocialActionDestination.FRIENDS, notices.last().destination)
            assertFalse(notices.last().isError)
            rig.vm.consumeActionNotice(notices.last().id)

            rig.repository.failNextRespond(incoming, accept = true, IllegalStateException("accept failed"))
            rig.vm.respond(incoming, accept = true)
            assertEquals(SocialActionDestination.FRIENDS, notices.last().destination)
            assertTrue(notices.last().isError)
            rig.vm.consumeActionNotice(notices.last().id)

            rig.vm.respond(incoming, accept = false)
            assertEquals(SocialActionDestination.FRIENDS, notices.last().destination)
            assertFalse(notices.last().isError)
            rig.vm.consumeActionNotice(notices.last().id)

            rig.repository.failNextRespond(incoming, accept = false, IllegalStateException("reject failed"))
            rig.vm.respond(incoming, accept = false)
            assertEquals(SocialActionDestination.FRIENDS, notices.last().destination)
            assertTrue(notices.last().isError)
            assertEquals(6, notices.size)
        } finally {
            collector.cancel()
            collectorScope.cancel()
            rig.close()
        }
    }

    @Test
    fun actionNoticesAreNotReplayedToCollectorsStartedLater() = runBlocking {
        val rig = Rig()
        val lateScope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val lateNotices = mutableListOf<SocialActionNotice>()
        try {
            rig.vm.sendRequest(profile("peer-1"))
            val collector = lateScope.launch { rig.vm.actionNotices.collect { lateNotices += it } }
            assertTrue(lateNotices.isEmpty())
            collector.cancel()
        } finally {
            lateScope.cancel()
            rig.close()
        }
    }

    @Test
    fun overlappingAcceptAndRejectKeepBusyUntilBothOperationsFinish() = runBlocking {
        val rig = Rig()
        val request = request("request-1")
        val acceptGate = rig.repository.enqueueRespondGate(request, accept = true)
        val rejectGate = rig.repository.enqueueRespondGate(request, accept = false)
        try {
            rig.vm.respond(request, accept = true)
            rig.vm.respond(request, accept = false)
            assertEquals(listOf(request.id to true, request.id to false), rig.repository.respondCalls)

            acceptGate.complete(Unit)
            val busyWhileRejectIsPending = rig.vm.state.value.busy
            rejectGate.complete(Unit)
            val busyAfterBothFinish = rig.vm.state.value.busy

            assertTrue("busy should remain true while a response is still pending", busyWhileRejectIsPending)
            assertFalse(busyAfterBothFinish)
        } finally {
            acceptGate.complete(Unit)
            rejectGate.complete(Unit)
            rig.close()
        }
    }

    private suspend fun awaitSearchCount(rig: Rig, count: Int) {
        withTimeout(2_000L) {
            while (rig.repository.searchedUsernames.size < count) yield()
        }
    }

    private class Rig(
        val repository: ControlledSocialRepository = ControlledSocialRepository(),
        debounceMillis: Long = 10_000L,
    ) {
        val uncaught = mutableListOf<Throwable>()
        private val parentScope = CoroutineScope(
            SupervisorJob() + Dispatchers.Unconfined + CoroutineExceptionHandler { _, error -> uncaught += error },
        )
        val vm = SocialViewModel(USER, repository, parentScope, debounceMillis).also { it.startListening() }

        fun close() {
            vm.stopListening()
            parentScope.cancel()
        }
    }

    private class ControlledSocialRepository : SocialRepository {
        private sealed interface Event<out T> {
            data class Snapshot<T>(val value: T) : Event<T>
            data class Failure(val error: Throwable) : Event<Nothing>
        }

        private data class ListenerCounts(var started: Int = 0, var active: Int = 0)
        private data class ActionPlan(val gate: CompletableDeferred<Unit>? = null, val error: Throwable? = null)
        private data class SearchPlan(val gate: CompletableDeferred<PublicProfile?>, val ignoreCancellation: Boolean)

        private data class RequestStream(val events: MutableSharedFlow<Event<List<FriendRequest>>>, var active: Boolean = false)
        private data class FriendStream(val events: MutableSharedFlow<Event<List<Friend>>>, var active: Boolean = false)

        private val requestStreams = mutableMapOf<Pair<String, Boolean>, MutableList<RequestStream>>()
        private val friendStreams = mutableMapOf<String, MutableList<FriendStream>>()
        private val requestCounts = mutableMapOf<Pair<String, Boolean>, ListenerCounts>()
        private val friendCounts = mutableMapOf<String, ListenerCounts>()
        private val profilePlans = mutableMapOf<String, MutableList<CompletableDeferred<PublicProfile?>>>()
        private val nonCancellableProfileUids = mutableSetOf<String>()
        private val searchPlans = mutableMapOf<String, MutableList<SearchPlan>>()
        private val searchResults = mutableMapOf<String, PublicProfile?>()
        private val sendPlans = mutableMapOf<Pair<String, String>, MutableList<ActionPlan>>()
        private val respondPlans = mutableMapOf<Pair<String, Boolean>, MutableList<ActionPlan>>()

        val sendCalls = mutableListOf<Pair<String, String>>()
        val respondCalls = mutableListOf<Pair<String, Boolean>>()
        val searchedUsernames = mutableListOf<String>()

        override suspend fun claimUsername(uid: String, username: String, displayName: String) =
            PublicProfile(uid, username, displayName)

        override suspend fun findByUsername(username: String): PublicProfile? {
            searchedUsernames += username
            val normalized = normalizeUsername(username)
            val plan = searchPlans[normalized]?.takeIf { it.isNotEmpty() }?.removeAt(0)
            if (plan != null) {
                return if (plan.ignoreCancellation) withContext(NonCancellable) { plan.gate.await() } else plan.gate.await()
            }
            return searchResults[normalized]
        }

        fun enqueueSearchGate(query: String, ignoreCancellation: Boolean = false): CompletableDeferred<PublicProfile?> =
            CompletableDeferred<PublicProfile?>().also {
                searchPlans.getOrPut(normalizeUsername(query)) { mutableListOf() }.add(SearchPlan(it, ignoreCancellation))
            }

        fun setSearchResult(query: String, result: PublicProfile?) {
            searchResults[normalizeUsername(query)] = result
        }

        override suspend fun getPublicProfile(uid: String): PublicProfile? {
            val gate = profilePlans[uid]?.takeIf { it.isNotEmpty() }?.removeAt(0)
            return if (gate != null) {
                if (uid in nonCancellableProfileUids) withContext(NonCancellable) { gate.await() } else gate.await()
            } else PublicProfile(uid, "user_$uid", "Name $uid")
        }

        override fun observeRequests(uid: String, outgoing: Boolean): Flow<List<FriendRequest>> = flow {
            val stream = newRequestStream(uid, outgoing)
            val counts = requestCounts.getOrPut(uid to outgoing) { ListenerCounts() }
            counts.started++
            counts.active++
            stream.active = true
            try {
                stream.events.collect { event ->
                    when (event) {
                        is Event.Snapshot -> emit(event.value)
                        is Event.Failure -> throw event.error
                    }
                }
            } finally {
                counts.active--
                stream.active = false
            }
        }

        override fun observeFriends(uid: String): Flow<List<Friend>> = flow {
            val stream = newFriendStream(uid)
            val counts = friendCounts.getOrPut(uid) { ListenerCounts() }
            counts.started++
            counts.active++
            stream.active = true
            try {
                stream.events.collect { event ->
                    when (event) {
                        is Event.Snapshot -> emit(event.value)
                        is Event.Failure -> throw event.error
                    }
                }
            } finally {
                counts.active--
                stream.active = false
            }
        }

        override suspend fun sendRequest(fromUid: String, toUid: String) {
            sendCalls += fromUid to toUid
            runPlan(sendPlans[fromUid to toUid])
        }

        override suspend fun respondToRequest(request: FriendRequest, accept: Boolean) {
            respondCalls += request.id to accept
            runPlan(respondPlans[request.id to accept])
        }

        fun publishIncoming(requests: List<FriendRequest>) = publishIncomingFor(USER.uid, requests)
        fun publishIncomingFor(uid: String, requests: List<FriendRequest>) = publish(currentRequestStream(uid, false).events, requests)
        fun publishIncomingOnStream(uid: String, streamIndex: Int, requests: List<FriendRequest>) =
            publish(requestStreams.getValue(uid to false)[streamIndex].events, requests)
        fun publishOutgoing(requests: List<FriendRequest>) = publish(currentRequestStream(USER.uid, true).events, requests)
        fun publishFriends(friends: List<Friend>) = publish(currentFriendStream(USER.uid).events, friends)
        fun failIncoming(error: Throwable) = failIncomingFor(USER.uid, error)
        fun failIncomingFor(uid: String, error: Throwable) = fail(currentRequestStream(uid, false).events, error)
        fun failOutgoing(error: Throwable) = fail(currentRequestStream(USER.uid, true).events, error)
        fun failFriends(error: Throwable) = fail(currentFriendStream(USER.uid).events, error)

        fun activeRequestListeners(uid: String, outgoing: Boolean) = requestCounts[uid to outgoing]?.active ?: 0
        fun startedRequestListeners(uid: String, outgoing: Boolean) = requestCounts[uid to outgoing]?.started ?: 0
        fun activeFriendListeners(uid: String) = friendCounts[uid]?.active ?: 0
        fun startedFriendListeners(uid: String) = friendCounts[uid]?.started ?: 0

        fun enqueueProfileGate(uid: String): CompletableDeferred<PublicProfile?> = CompletableDeferred<PublicProfile?>().also {
            profilePlans.getOrPut(uid) { mutableListOf() }.add(it)
        }

        fun failNextProfile(uid: String, error: Throwable) {
            enqueueProfileGate(uid).completeExceptionally(error)
        }

        fun enqueueNonCancellableProfileGate(uid: String): CompletableDeferred<PublicProfile?> {
            nonCancellableProfileUids += uid
            return enqueueProfileGate(uid)
        }

        fun enqueueSendGate(fromUid: String, toUid: String): CompletableDeferred<Unit> =
            CompletableDeferred<Unit>().also { sendPlans.getOrPut(fromUid to toUid) { mutableListOf() }.add(ActionPlan(gate = it)) }

        fun enqueueSendFailureGate(fromUid: String, toUid: String, error: Throwable): CompletableDeferred<Unit> =
            CompletableDeferred<Unit>().also {
                sendPlans.getOrPut(fromUid to toUid) { mutableListOf() }.add(ActionPlan(gate = it, error = error))
            }

        fun failNextSend(fromUid: String, toUid: String, error: Throwable) {
            sendPlans.getOrPut(fromUid to toUid) { mutableListOf() }.add(ActionPlan(error = error))
        }

        fun enqueueRespondGate(request: FriendRequest, accept: Boolean): CompletableDeferred<Unit> =
            CompletableDeferred<Unit>().also { respondPlans.getOrPut(request.id to accept) { mutableListOf() }.add(ActionPlan(gate = it)) }

        fun failNextRespond(request: FriendRequest, accept: Boolean, error: Throwable) {
            respondPlans.getOrPut(request.id to accept) { mutableListOf() }.add(ActionPlan(error = error))
        }

        private suspend fun runPlan(plans: MutableList<ActionPlan>?) {
            val plan = plans?.takeIf { it.isNotEmpty() }?.removeAt(0) ?: ActionPlan()
            plan.gate?.await()
            plan.error?.let { throw it }
        }

        private fun newRequestStream(uid: String, outgoing: Boolean) = RequestStream(
            MutableSharedFlow<Event<List<FriendRequest>>>(extraBufferCapacity = 8),
        ).also { requestStreams.getOrPut(uid to outgoing) { mutableListOf() }.add(it) }

        private fun newFriendStream(uid: String) = FriendStream(
            MutableSharedFlow<Event<List<Friend>>>(extraBufferCapacity = 8),
        ).also { friendStreams.getOrPut(uid) { mutableListOf() }.add(it) }

        private fun currentRequestStream(uid: String, outgoing: Boolean) =
            requestStreams[uid to outgoing]?.lastOrNull { it.active } ?: error("No active request stream for $uid/$outgoing")

        private fun currentFriendStream(uid: String) =
            friendStreams[uid]?.lastOrNull { it.active } ?: error("No active friends stream for $uid")

        private fun <T> publish(flow: MutableSharedFlow<Event<T>>, value: T) {
            check(flow.tryEmit(Event.Snapshot(value))) { "No listener capacity for snapshot" }
        }

        private fun <T> fail(flow: MutableSharedFlow<Event<T>>, error: Throwable) {
            check(flow.tryEmit(Event.Failure(error))) { "No listener capacity for failure" }
        }

        private fun normalizeUsername(query: String) = query.trim().removePrefix("@").lowercase()
    }

    private companion object {
        val USER = ChatUser("uid-me", "me@example.test", "Me")

        fun profile(uid: String) = PublicProfile(uid, "user_$uid", "Name $uid")

        fun request(
            id: String,
            sender: String = "sender-1",
            recipient: String = USER.uid,
        ) = FriendRequest(id, sender, recipient, "pending", 1L)
    }
}
