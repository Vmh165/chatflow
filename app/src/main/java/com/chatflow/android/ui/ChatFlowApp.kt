package com.chatflow.android.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.chatflow.android.BuildConfig
import com.chatflow.android.ChatFlowApplication
import com.chatflow.android.data.backend.BackendCallLogRepository
import com.chatflow.android.data.backend.BackendConversationRepository
import com.chatflow.android.data.backend.BackendSessionStore
import com.chatflow.android.domain.auth.AuthRepository
import com.chatflow.android.feature.auth.AuthScreen
import com.chatflow.android.feature.auth.AuthViewModel
import com.chatflow.android.feature.call.CallDialog
import com.chatflow.android.feature.call.CallViewModel
import com.chatflow.android.feature.chat.BackendChatListScreen
import com.chatflow.android.feature.chat.ChatScreen
import com.chatflow.android.feature.chat.ChatViewModel
import com.chatflow.android.feature.demo.ChatFlowDemoApp
import com.chatflow.android.feature.notifications.BackendNotificationViewModel
import com.chatflow.android.feature.notifications.BackendNotificationsScreen
import com.chatflow.android.feature.profile.BackendProfileScreen
import com.chatflow.android.feature.profile.BackendProfileViewModel
import com.chatflow.android.feature.social.BackendSocialScreen
import com.chatflow.android.feature.social.BackendSocialViewModel
import com.chatflow.android.ui.theme.ChatFlowTheme
import io.socket.client.IO

private enum class MainTab {
    CHATS,
    FRIENDS,
    NOTIFICATIONS,
    PROFILE,
}

@Composable
fun ChatFlowApp() {
    ChatFlowTheme {
        if (BuildConfig.CHATFLOW_UI_DEMO_MODE) {
            ChatFlowDemoApp()
            return@ChatFlowTheme
        }
        val application = LocalContext.current.applicationContext as ChatFlowApplication
        AuthenticatedApp(application, application.authRepository)
    }
}

@Composable
private fun AuthenticatedApp(application: ChatFlowApplication, repository: AuthRepository) {
    val authViewModel: AuthViewModel = viewModel(factory = AuthViewModel.factory(repository))
    val authState by authViewModel.uiState.collectAsStateWithLifecycle()
    val user = authState.currentUser

    if (user == null || authState.isLoading) {
        AuthScreen(
            state = authState,
            onDisplayNameChange = authViewModel::onDisplayNameChanged,
            onEmailChange = authViewModel::onEmailChanged,
            onPasswordChange = authViewModel::onPasswordChanged,
            onSubmit = authViewModel::submit,
            onResetPassword = authViewModel::sendPasswordReset,
            onModeChange = authViewModel::setRegistrationMode,
            onUsernameChange = authViewModel::onUsernameChanged,
            showPasswordReset = false,
        )
        return
    }

    var currentTab by remember(user.uid) { mutableStateOf(MainTab.CHATS) }

    // ── Root-level CallViewModel ──────────────────────────────────────────────
    // Instantiated at this level so incoming calls are received regardless of
    // which screen (chat, friends, notifications, profile) the user is on.
    val context = LocalContext.current
    val callSocket = remember(user.uid) {
        val token = BackendSessionStore(context.applicationContext).accessToken()
        if (token.isNullOrBlank()) null else runCatching {
            IO.socket(
                BuildConfig.CHATFLOW_API_BASE_URL,
                IO.Options.builder()
                    .setAuth(mapOf("token" to token))
                    .setReconnection(true)
                    .setForceNew(true)
                    .build(),
            )
        }.getOrNull()
    }
    val callViewModel: CallViewModel = viewModel(
        key = "backend-call-${user.uid}",
        factory = CallViewModel.factory(context.applicationContext) { callSocket },
    )
    val callSession by callViewModel.callSession.collectAsStateWithLifecycle()
    val remoteVideoTrack by callViewModel.remoteVideoTrack.collectAsStateWithLifecycle()

    val notificationRepository = remember(user.uid) { application.backendNotificationRepository }
    val notificationViewModel: BackendNotificationViewModel = viewModel(
        key = "backend-notifications-${user.uid}",
        factory = BackendNotificationViewModel.factory(notificationRepository),
    )
    val notificationState by notificationViewModel.state.collectAsStateWithLifecycle()

    val profileRepository = remember(user.uid) { application.backendProfileRepository }
    val profileViewModel: BackendProfileViewModel = viewModel(
        key = "backend-profile-${user.uid}",
        factory = BackendProfileViewModel.factory(profileRepository),
    )
    val profileState by profileViewModel.state.collectAsStateWithLifecycle()

    val socialRepository = remember(user.uid) { application.backendSocialRepository }
    val backendSocialViewModel: BackendSocialViewModel = viewModel(
        key = "backend-social-${user.uid}",
        factory = BackendSocialViewModel.factory(socialRepository),
    )
    val backendSocialState by backendSocialViewModel.state.collectAsStateWithLifecycle()

    val groupRepository = remember(user.uid) { application.backendGroupRepository }

    val chatRepository = remember(user.uid) { application.conversationRepository as BackendConversationRepository }
    val callLogRepository = remember(user.uid, chatRepository) {
        BackendCallLogRepository(
            context = application.applicationContext,
            sharedSocketProvider = { chatRepository.sharedSocket() },
            isBackendEndpointEnabled = false,
        )
    }
    val chatSocialAdapter = remember(user.uid) { application.socialRepository }
    val chatViewModel: ChatViewModel = viewModel(
        key = "backend-chat-${user.uid}",
        factory = ChatViewModel.factory(
            user = user,
            conversations = chatRepository,
            social = chatSocialAdapter,
            groupRepository = groupRepository,
            callLogRepository = callLogRepository,
        ),
    )
    val chatState by chatViewModel.state.collectAsStateWithLifecycle()

    DisposableEffect(user.uid, profileViewModel, notificationViewModel, callViewModel) {
        callViewModel.startSignaling()
        notificationViewModel.start()
        profileViewModel.start()
        backendSocialViewModel.start()
        chatViewModel.startListening()
        onDispose {
            callViewModel.stopSignaling()
            notificationViewModel.stop()
            notificationRepository.close()
            profileViewModel.stop()
            backendSocialViewModel.stop()
            chatViewModel.stopListening()
            chatRepository.close()
        }
    }

    val unreadChatsCount = remember(chatState.conversations) {
        chatState.conversations.count { it.first.unreadCount > 0 }
    }

    // ── Root overlay: call dialog shown over any screen ──────────────────────
    Box(modifier = Modifier.fillMaxSize()) {
        // Main content
        if (chatState.currentConversationId != null) {
            ChatScreen(
                state = chatState,
                currentUid = user.uid,
                onBack = {
                    chatViewModel.closeConversation()
                },
                onTextChange = chatViewModel::changeText,
                onSend = chatViewModel::send,
                onRetry = chatViewModel::retryMessages,
                onReply = chatViewModel::setReplyingTo,
                onCancelReply = { chatViewModel.setReplyingTo(null) },
                onBeginEdit = chatViewModel::setEditingMessage,
                onCancelEdit = { chatViewModel.setEditingMessage(null) },
                onRecall = chatViewModel::recallMessage,
                onPin = chatViewModel::pinMessage,
                onAttachFile = chatViewModel::setAttachedFile,
                onLoadMore = chatViewModel::loadMoreMessages,
                onStartCall = { peerUid, peerName, peerAvatarUrl, callType ->
                    callViewModel.startOutgoingCall(peerUid, peerName, peerAvatarUrl, callType)
                },
                groupRepository = groupRepository,
                socialRepository = socialRepository,
            )
        } else {
            when (currentTab) {
                MainTab.CHATS -> {
                    BackendChatListScreen(
                        conversations = chatState.conversations,
                        friends = backendSocialState.friends,
                        loading = chatState.loading,
                        error = chatState.error ?: chatState.messageLoadError,
                        unreadNotificationsCount = notificationState.unreadCount,
                        pendingRequestsCount = backendSocialState.incoming.size,
                        onOpenConversation = { id, peer, title, isGroup ->
                            chatViewModel.openExisting(id, peer, title, isGroup)
                        },
                        onOpenFriend = { friend -> chatViewModel.openWith(friend) },
                        onCreateGroup = { name, desc, members ->
                            chatViewModel.createGroup(name, desc, members)
                        },
                        onRefresh = chatViewModel::retryConversations,
                        onOpenSocial = { currentTab = MainTab.FRIENDS },
                        onOpenNotifications = { currentTab = MainTab.NOTIFICATIONS },
                        onOpenProfile = { currentTab = MainTab.PROFILE },
                    )
                }
                MainTab.FRIENDS -> {
                    BackendSocialScreen(
                        user = user,
                        state = backendSocialState,
                        unreadNotificationsCount = notificationState.unreadCount,
                        unreadChatsCount = unreadChatsCount,
                        onQueryChange = backendSocialViewModel::changeQuery,
                        onRefresh = backendSocialViewModel::refresh,
                        onSendRequest = backendSocialViewModel::sendRequest,
                        onAccept = backendSocialViewModel::accept,
                        onReject = backendSocialViewModel::reject,
                        onCancel = backendSocialViewModel::cancel,
                        onRemoveFriend = backendSocialViewModel::removeFriend,
                        onOpenChat = { friend ->
                            friend.toPublicProfile()?.let(chatViewModel::openWith)
                        },
                        onOpenChats = { currentTab = MainTab.CHATS },
                        onOpenNotifications = { currentTab = MainTab.NOTIFICATIONS },
                        onOpenProfile = { currentTab = MainTab.PROFILE },
                        modifier = Modifier.fillMaxSize(),
                    )
                }
                MainTab.NOTIFICATIONS -> {
                    BackendNotificationsScreen(
                        state = notificationState,
                        pendingRequestsCount = backendSocialState.incoming.size,
                        unreadChatsCount = unreadChatsCount,
                        onRefresh = notificationViewModel::refresh,
                        onNotificationClick = { notif ->
                            // Mark read
                            notificationViewModel.markAsRead(notif.id)
                            // Navigate to relevant content
                            val type = notif.type.uppercase()
                            when {
                                !notif.conversationId.isNullOrBlank() -> {
                                    val isGroup = type.startsWith("GROUP") || type.startsWith("MEMBER")
                                    chatViewModel.openExisting(notif.conversationId, null, null, isGroup)
                                    currentTab = MainTab.CHATS
                                }
                                type == "FRIEND_REQUEST" || type == "FRIEND_ACCEPT" || type == "FRIEND_ACCEPTED" -> {
                                    currentTab = MainTab.FRIENDS
                                }
                                else -> { /* stay on notifications */ }
                            }
                        },
                        onLoadMore = notificationViewModel::loadMore,
                        onBack = { currentTab = MainTab.CHATS },
                        onOpenChats = { currentTab = MainTab.CHATS },
                        onOpenSocial = { currentTab = MainTab.FRIENDS },
                        onOpenProfile = { currentTab = MainTab.PROFILE },
                        modifier = Modifier.fillMaxSize(),
                    )
                }
                MainTab.PROFILE -> {
                    BackendProfileScreen(
                        user = user,
                        state = profileState,
                        unreadNotificationsCount = notificationState.unreadCount,
                        pendingRequestsCount = backendSocialState.incoming.size,
                        unreadChatsCount = unreadChatsCount,
                        onRefresh = profileViewModel::refresh,
                        onSave = profileViewModel::save,
                        onUploadAvatar = profileViewModel::uploadAvatar,
                        onLoadAvatar = profileViewModel::loadAvatar,
                        onSetPresence = profileViewModel::setPresence,
                        onOpenChats = { currentTab = MainTab.CHATS },
                        onOpenSocial = { currentTab = MainTab.FRIENDS },
                        onOpenNotifications = { currentTab = MainTab.NOTIFICATIONS },
                        onSignOut = authViewModel::signOut,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }
        }

        // ── Root-level call dialog overlay (shown on top of all screens) ──────
        callSession?.let { session ->
            CallDialog(
                session = session,
                onAccept = { callViewModel.acceptCall() },
                onReject = { callViewModel.rejectCall() },
                onEndCall = { callViewModel.endCall() },
                onToggleMute = { callViewModel.toggleMute() },
                onToggleSpeaker = { callViewModel.toggleSpeaker() },
                onToggleVideo = { callViewModel.toggleVideo() },
                onSwitchCamera = { callViewModel.switchCamera() },
                onDismiss = { callViewModel.dismissCallDialog() },
                remoteVideoTrack = remoteVideoTrack,
                localVideoTrack = callViewModel.localVideoTrack(),
                onBindRenderer = callViewModel::bindRenderer,
                onUnbindRenderer = callViewModel::unbindRenderer,
            )
        }
    }
}
