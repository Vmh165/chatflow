package com.chatflow.android.feature.auth

import com.chatflow.android.domain.auth.AuthFieldErrors
import com.chatflow.android.domain.auth.ChatUser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AuthUiStateAccountSwitchTest {
    @Test
    fun switchingAccountsClearsPreviousProfileAndErrors() {
        val stateA = AuthUiState(
            currentUser = ChatUser("uid-a", "a@example.test", "Account A"),
            profileName = "Account A",
            profileBio = "Private bio from A",
            profileLoading = true,
            profileSaving = true,
            fieldErrors = AuthFieldErrors(email = "stale error"),
            errorMessage = "stale failure",
        )

        val stateB = stateA.withAuthenticatedAccount(
            ChatUser("uid-b", "b@example.test", "Account B"),
            shouldSyncProfile = false,
        )

        assertEquals("uid-b", stateB.currentUser?.uid)
        assertEquals("Account B", stateB.profileName)
        assertEquals("", stateB.profileBio)
        assertEquals(false, stateB.profileLoading)
        assertEquals(false, stateB.profileSaving)
        assertEquals(AuthFieldErrors(), stateB.fieldErrors)
        assertNull(stateB.errorMessage)
    }

    @Test
    fun signingOutClearsAccountScopedProfileState() {
        val state = AuthUiState(
            currentUser = ChatUser("uid-a", "a@example.test", "Account A"),
            profileSynced = true,
            profileSyncLoading = true,
            profileName = "Account A",
            profileBio = "Private bio from A",
            profileLoading = true,
            profileSaving = true,
            fieldErrors = AuthFieldErrors(email = "stale error"),
            errorMessage = "stale failure",
            infoMessage = "stale status",
        ).clearAuthenticatedAccount()

        assertNull(state.currentUser)
        assertNull(state.profileSynced)
        assertEquals(false, state.profileSyncLoading)
        assertEquals("", state.profileName)
        assertEquals("", state.profileBio)
        assertEquals(false, state.profileLoading)
        assertEquals(false, state.profileSaving)
        assertEquals(AuthFieldErrors(), state.fieldErrors)
        assertNull(state.errorMessage)
        assertNull(state.infoMessage)
    }
}
