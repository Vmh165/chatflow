package com.chatflow.android.feature.chat

import com.chatflow.android.domain.social.FriendRequest
import com.chatflow.android.domain.social.PublicProfile
import com.chatflow.android.feature.social.SocialUiState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OutgoingSectionUiStateTest {
    @Test
    fun notificationTimelineCombinesDirectionsAndSortsNewestFirst() {
        val received = FriendRequest("received", "a", "me", "pending", 10L)
        val sent = FriendRequest("sent", "me", "b", "pending", 20L)

        val timeline = buildFriendRequestTimeline(listOf(received), listOf(sent))

        assertEquals(listOf(sent to true, received to false), timeline)
    }

    @Test
    fun loadingDoesNotShowEmptyState() {
        val ui = outgoingSectionUiState(SocialUiState(outgoingLoading = true))

        assertTrue(ui.loading)
        assertFalse(ui.showEmpty)
        assertNull(ui.error)
    }

    @Test
    fun successfulEmptySnapshotShowsEmptyState() {
        val ui = outgoingSectionUiState(SocialUiState(outgoingLoading = false))

        assertFalse(ui.loading)
        assertTrue(ui.showEmpty)
        assertNull(ui.error)
    }

    @Test
    fun listenerErrorShowsErrorAndDoesNotClaimListIsEmpty() {
        val ui = outgoingSectionUiState(SocialUiState(outgoingLoading = false, outgoingError = "listener error"))

        assertEquals("listener error", ui.error)
        assertFalse(ui.showEmpty)
    }

    @Test
    fun retainedRequestsRemainVisibleWithError() {
        val request = FriendRequest("out-1", "me", "peer", "pending", 1L)
        val ui = outgoingSectionUiState(
            SocialUiState(outgoing = listOf(request), outgoingLoading = false, outgoingError = "profile error"),
        )

        assertEquals(listOf(request), ui.requests)
        assertEquals("profile error", ui.error)
        assertFalse(ui.showEmpty)
    }

    @Test
    fun successfulLaterSnapshotClearsErrorAndRestoresNormalState() {
        val request = FriendRequest("out-2", "me", "peer", "pending", 2L)
        val ui = outgoingSectionUiState(SocialUiState(outgoing = listOf(request), outgoingLoading = false))

        assertEquals(listOf(request), ui.requests)
        assertNull(ui.error)
        assertFalse(ui.loading)
        assertFalse(ui.showEmpty)
    }

    @Test
    fun retryInProgressKeepsRetryVisibleButDisabled() {
        val ui = outgoingSectionUiState(SocialUiState(outgoingLoading = true, outgoingRetrying = true))

        assertTrue(ui.loading)
        assertTrue(ui.retrying)
        assertTrue(ui.showRetry)
        assertFalse(ui.showEmpty)
    }

    @Test
    fun retryIsAvailableAfterListenerError() {
        val ui = outgoingSectionUiState(
            SocialUiState(outgoingLoading = false, outgoingError = "listener error"),
        )

        assertTrue(ui.showRetry)
        assertFalse(ui.retrying)
        assertFalse(ui.showEmpty)
    }

    @Test
    fun friendsSectionDoesNotShowEmptyUntilSuccessfulSnapshotAndKeepsRowsDuringRetry() {
        val row = com.chatflow.android.domain.social.Friend("friend", 1L) to PublicProfile("friend", "friend", "Friend")
        val loading = friendsSectionUiState(SocialUiState(friendsLoading = true))
        assertTrue(loading.loading)
        assertFalse(loading.showEmpty)

        val retrying = friendsSectionUiState(
            SocialUiState(friends = listOf(row), friendsLoading = true, friendsRetrying = true),
        )
        assertEquals(listOf(row), retrying.friends)
        assertTrue(retrying.showRetry)
        assertTrue(retrying.retrying)
        assertFalse(retrying.showEmpty)
    }

    @Test
    fun friendsSectionExposesRetryOnErrorAndEmptyOnlyAfterSuccessfulEmptySnapshot() {
        val failed = friendsSectionUiState(
            SocialUiState(friendsLoading = false, friendsError = "listener error"),
        )
        assertEquals("listener error", failed.error)
        assertTrue(failed.showRetry)
        assertFalse(failed.retrying)
        assertFalse(failed.showEmpty)

        val recoveredEmpty = friendsSectionUiState(SocialUiState(friendsLoading = false))
        assertNull(recoveredEmpty.error)
        assertFalse(recoveredEmpty.loading)
        assertTrue(recoveredEmpty.showEmpty)
        assertFalse(recoveredEmpty.showRetry)
    }
}
