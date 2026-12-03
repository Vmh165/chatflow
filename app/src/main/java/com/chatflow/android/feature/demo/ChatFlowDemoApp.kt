package com.chatflow.android.feature.demo

import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.chatflow.android.ui.theme.ChatFlowTheme

@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun ChatFlowDemoApp(viewModel: DemoViewModel = viewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    BackHandler(enabled = state.screen !in setOf(DemoScreen.LOGIN, DemoScreen.REGISTER)) { viewModel.back() }
    ChatFlowTheme {
        when (state.screen) {
            DemoScreen.LOGIN, DemoScreen.REGISTER -> DemoAuthScreen(
                state, viewModel::setAuthName, viewModel::setAuthUsername, viewModel::setAuthEmail,
                viewModel::setAuthPassword, viewModel::setAuthPasswordConfirm, viewModel::submitAuth,
                viewModel::showLogin, viewModel::showRegister,
            )
            DemoScreen.HOME -> DemoHomeScreen(
                state, onSelectTab = viewModel::selectTab, onQueryChange = viewModel::setQuery,
                onSearch = { viewModel.navigate(DemoScreen.SEARCH) },
                onNewConversation = { viewModel.selectTab(DemoTab.FRIENDS) },
                onOpenProfile = { viewModel.selectTab(DemoTab.PROFILE) }, onOpenConversation = viewModel::openConversation,
            )
            DemoScreen.CHAT -> DemoChatScreen(
                state, viewModel.selectedConversation(), onBack = viewModel::back,
                onOpenDetails = {
                    val selected = viewModel.selectedConversation()
                    if (selected?.groupId != null) viewModel.openGroup(selected.groupId)
                    else selected?.let { viewModel.openPersonByUsername(it.username) }
                },
                onDraftChange = viewModel::setMessageDraft, onSend = viewModel::sendMessage,
                onAttachmentMenu = viewModel::openAttachmentMenu, onAttachDemoItem = viewModel::attachDemoItem,
                onMessageLongPress = viewModel::openMessageMenu, onEditMessage = viewModel::prepareEditMessage,
                onEditDraftChange = viewModel::setEditMessageDraft, onSaveEdit = viewModel::saveEditedMessage,
                onConfirmDelete = viewModel::confirmDeleteMessage, onDeleteMessage = viewModel::deleteSelectedMessage,
                onCloseDialog = viewModel::closeDialog, onNotice = viewModel::showNotice,
            )
            DemoScreen.FRIENDS, DemoScreen.SEARCH -> DemoFriendsScreen(
                state, viewModel.selectedPerson(), onSelectTab = viewModel::selectTab, onBack = viewModel::back,
                onQueryChange = viewModel::setFriendQuery, onSendRequest = viewModel::sendFriendRequest,
                onAccept = viewModel::acceptRequest, onReject = viewModel::rejectRequest,
                onCancel = viewModel::cancelRequest, onOpenPerson = viewModel::openPerson, onStartChat = viewModel::startChat,
            )
            DemoScreen.GROUPS, DemoScreen.GROUP_DETAIL -> DemoGroupsScreen(
                state, viewModel.selectedGroup(), viewModel::selectTab, viewModel::back, viewModel::createDemoGroup,
                viewModel::openGroup, viewModel::openGroupMenu, viewModel::prepareEditGroup,
                viewModel::setGroupNameDraft, viewModel::saveGroupName, viewModel::closeDialog, viewModel::openGroupChat,
            )
            DemoScreen.NOTIFICATIONS -> DemoNotificationsScreen(
                state, viewModel::selectTab, viewModel::markNotificationRead, viewModel::markAllNotificationsRead,
            )
            DemoScreen.PROFILE -> DemoProfileScreen(
                state, onSelectTab = viewModel::selectTab, onBack = viewModel::back,
                onBeginEdit = viewModel::beginEditProfile, onNameChange = viewModel::setEditName,
                onBioChange = viewModel::setEditBio, onPhoneChange = viewModel::setEditPhone,
                onAvatarChange = viewModel::setAvatarUri, onSave = viewModel::saveProfile,
                onCancel = viewModel::cancelProfileEdit, onOpenSettings = { viewModel.navigate(DemoScreen.SETTINGS) },
            )
            DemoScreen.SETTINGS -> DemoSettingsScreen(
                state, onBack = viewModel::back, onNotificationsChange = viewModel::setNotificationsEnabled,
                onReadReceiptsChange = viewModel::setReadReceiptsEnabled, onOnlineStatusChange = viewModel::setOnlineStatusEnabled,
                onSignOut = viewModel::showSignOutConfirmation, onConfirmSignOut = viewModel::signOutDemo,
                onCloseDialog = viewModel::closeDialog,
            )
            DemoScreen.PERSON_PROFILE -> DemoPersonProfileScreen(
                viewModel.selectedPerson(), isFriend = viewModel.selectedPerson()?.let { person -> state.friends.any { it.id == person.id } } == true,
                requestSent = viewModel.selectedPerson()?.let { person -> state.sentRequests.any { it.person.id == person.id } } == true,
                onBack = viewModel::back,
                onStartChat = { viewModel.selectedPerson()?.let { viewModel.startChat(it.id) } },
                onSendRequest = { viewModel.selectedPerson()?.let { viewModel.sendFriendRequest(it.id) } },
            )
        }
    }
}
