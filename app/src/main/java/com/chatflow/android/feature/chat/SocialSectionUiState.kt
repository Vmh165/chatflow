package com.chatflow.android.feature.chat

import com.chatflow.android.domain.social.Friend
import com.chatflow.android.domain.social.FriendRequest
import com.chatflow.android.domain.social.PublicProfile
import com.chatflow.android.feature.social.SocialUiState

internal fun buildFriendRequestTimeline(
    incoming: List<FriendRequest>,
    outgoing: List<FriendRequest>,
): List<Pair<FriendRequest, Boolean>> =
    (incoming.map { it to false } + outgoing.map { it to true })
        .sortedByDescending { it.first.createdAtEpochMillis ?: 0L }

internal data class OutgoingSectionUiState(
    val requests: List<FriendRequest>,
    val loading: Boolean,
    val error: String?,
    val showEmpty: Boolean,
    val retrying: Boolean,
    val showRetry: Boolean,
)

internal fun outgoingSectionUiState(state: SocialUiState) = OutgoingSectionUiState(
    requests = state.outgoing,
    loading = state.outgoingLoading,
    error = state.outgoingError,
    showEmpty = !state.outgoingLoading && state.outgoingError == null && state.outgoing.isEmpty(),
    retrying = state.outgoingRetrying,
    showRetry = state.outgoingError != null || state.outgoingRetrying,
)

internal data class FriendsSectionUiState(
    val friends: List<Pair<Friend, PublicProfile?>>,
    val loading: Boolean,
    val error: String?,
    val retrying: Boolean,
    val showEmpty: Boolean,
    val showRetry: Boolean,
)

internal fun friendsSectionUiState(state: SocialUiState) = FriendsSectionUiState(
    friends = state.friends,
    loading = state.friendsLoading,
    error = state.friendsError,
    retrying = state.friendsRetrying,
    showEmpty = !state.friendsLoading && state.friendsError == null && state.friends.isEmpty(),
    showRetry = state.friendsError != null || state.friendsRetrying,
)
