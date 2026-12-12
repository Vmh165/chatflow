package com.chatflow.android.feature.demo

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DemoViewModelTest {
    private fun enterDemo(model: DemoViewModel) {
        model.setAuthEmail("demo@example.test")
        model.setAuthPassword("preview123")
        model.submitAuth()
        assertEquals(DemoScreen.HOME, model.state.value.screen)
        assertTrue(model.state.value.demoSession)
    }

    @Test fun authValidationAndDemoSessionAreLocalStateOnly() {
        val model = DemoViewModel()
        model.setAuthEmail("bad")
        model.setAuthPassword("short")
        model.submitAuth()
        assertEquals(DemoScreen.LOGIN, model.state.value.screen)
        assertNotNull(model.state.value.authError)
        enterDemo(model)
        assertTrue(model.state.value.notice!!.contains("không gửi"))
        assertEquals("", model.state.value.authPassword)
    }

    @Test fun navigationAndBackRestorePreviousScreen() {
        val model = DemoViewModel()
        enterDemo(model)
        model.navigate(DemoScreen.SEARCH)
        assertEquals(DemoScreen.SEARCH, model.state.value.screen)
        model.back()
        assertEquals(DemoScreen.HOME, model.state.value.screen)
    }

    @Test fun profileEditCommitsAndCancelLeavesSavedDataIntact() {
        val model = DemoViewModel()
        val original = model.state.value.profileBio
        model.beginEditProfile()
        model.setEditBio("")
        model.setAvatarUri("content://local/demo")
        model.cancelProfileEdit()
        assertEquals(original, model.state.value.profileBio)
        assertNull(model.state.value.profileAvatarUri)
        model.beginEditProfile()
        model.setEditName("  Anh  ")
        model.setEditBio("")
        model.saveProfile()
        assertEquals("Anh", model.state.value.profileName)
        assertEquals("", model.state.value.profileBio)
        assertFalse(model.state.value.editingProfile)
    }

    @Test fun messageSendEditAndRecallUpdateConversationState() {
        val model = DemoViewModel()
        enterDemo(model)
        model.openConversation("c-lan")
        model.setMessageDraft(" hello ")
        model.sendMessage()
        val sent = model.selectedConversation()!!.messages.last()
        assertEquals("hello", sent.text)
        assertEquals("", model.state.value.messageDraft)
        model.openMessageMenu("c-lan", sent.id)
        model.prepareEditMessage()
        model.setEditMessageDraft("edited")
        model.saveEditedMessage()
        assertEquals("edited", model.selectedConversation()!!.messages.last().text)
        model.openMessageMenu("c-lan", sent.id)
        model.deleteSelectedMessage()
        assertTrue(model.selectedConversation()!!.messages.none { it.id == sent.id })
    }

    @Test fun requestActionsUpdateListsAndFriends() {
        val model = DemoViewModel()
        val request = model.state.value.incomingRequests.first()
        model.acceptRequest(request.id)
        assertTrue(model.state.value.incomingRequests.none { it.id == request.id })
        assertTrue(model.state.value.friends.any { it.id == request.person.id })
        val sent = model.state.value.sentRequests.first()
        model.cancelRequest(sent.id)
        assertTrue(model.state.value.sentRequests.none { it.id == sent.id })
    }

    @Test fun notificationReadAndGroupActionsUpdateState() {
        val model = DemoViewModel()
        val unread = model.state.value.notifications.first { it.unread }
        model.markNotificationRead(unread.id)
        assertFalse(model.state.value.notifications.first { it.id == unread.id }.unread)
        val group = model.state.value.groups.first()
        model.openGroup(group.id)
        model.openGroupMenu()
        model.prepareEditGroup()
        model.setGroupNameDraft("Studio")
        model.saveGroupName()
        assertEquals("Studio", model.selectedGroup()!!.name)
    }

    @Test fun settingsAndSignOutAreStateful() {
        val model = DemoViewModel()
        enterDemo(model)
        model.setNotificationsEnabled(false)
        model.setReadReceiptsEnabled(false)
        model.setOnlineStatusEnabled(false)
        assertFalse(model.state.value.notificationsEnabled)
        assertFalse(model.state.value.readReceiptsEnabled)
        assertFalse(model.state.value.onlineStatusEnabled)
        model.showSignOutConfirmation()
        assertEquals(DemoDialog.SIGN_OUT, model.state.value.dialog)
        model.signOutDemo()
        assertEquals(DemoScreen.LOGIN, model.state.value.screen)
        assertFalse(model.state.value.demoSession)
    }
}
