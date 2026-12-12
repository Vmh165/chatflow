package com.chatflow.android.feature.chat

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.Reply
import androidx.compose.material.icons.automirrored.outlined.Send
import androidx.compose.material.icons.outlined.AddCircleOutline
import androidx.compose.material.icons.outlined.Call
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Videocam
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import com.chatflow.android.ChatFlowApplication
import com.chatflow.android.data.backend.BackendGroupRepository
import com.chatflow.android.data.backend.BackendSocialRepository
import com.chatflow.android.feature.call.CallType
import com.chatflow.android.feature.groups.GroupDetailScreen
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.chatflow.android.BuildConfig
import com.chatflow.android.data.backend.BackendApiClient
import com.chatflow.android.data.backend.BackendSessionStore
import com.chatflow.android.domain.chat.ChatMessage
import com.chatflow.android.domain.chat.MessageType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import com.chatflow.android.ui.components.ChatFlowAttachmentMenu
import com.chatflow.android.ui.components.ChatFlowAvatar
import com.chatflow.android.ui.components.ChatFlowAvatarWithUrl
import com.chatflow.android.ui.components.ChatFlowEmptyState
import com.chatflow.android.ui.components.ChatFlowMessageBubble
import com.chatflow.android.ui.components.ChatFlowMessageContextMenu
import com.chatflow.android.ui.components.ChatFlowNotice
import com.chatflow.android.ui.components.ChatFlowTypingIndicator
import com.chatflow.android.ui.components.FullscreenImageDialog
import com.chatflow.android.ui.components.MessageDeliveryStatus
import com.chatflow.android.ui.components.UserPresenceStatus
import com.chatflow.android.ui.theme.ChatFlowTokens

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChatScreen(
    state: ChatUiState,
    currentUid: String,
    onBack: () -> Unit,
    onTextChange: (String) -> Unit,
    onSend: () -> Unit,
    onRetry: () -> Unit,
    onReply: (ChatMessage) -> Unit = {},
    onCancelReply: () -> Unit = {},
    onBeginEdit: (ChatMessage) -> Unit = {},
    onCancelEdit: () -> Unit = {},
    onRecall: (String) -> Unit = {},
    onPin: (String, Boolean) -> Unit = { _, _ -> },
    onAttachFile: (AttachedFile?) -> Unit = {},
    onLoadMore: () -> Unit = {},
    onStartCall: ((peerUid: String, peerName: String, peerAvatarUrl: String?, callType: CallType) -> Unit)? = null,
    groupRepository: BackendGroupRepository? = null,
    socialRepository: BackendSocialRepository? = null,
) {
    val listState = rememberLazyListState()
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()

    val actualGroupRepo = remember(context, groupRepository) {
        groupRepository
            ?: (context.applicationContext as? ChatFlowApplication)?.backendGroupRepository
            ?: BackendGroupRepository(context.applicationContext)
    }
    val actualSocialRepo = remember(context, socialRepository) {
        socialRepository
            ?: (context.applicationContext as? ChatFlowApplication)?.backendSocialRepository
    }

    var showGroupDetail by remember { mutableStateOf(false) }
    var showDirectChatInfo by remember { mutableStateOf(false) }

    if (showGroupDetail && state.isCurrentConversationGroup && state.currentConversationId != null) {
        GroupDetailScreen(
            groupId = state.currentConversationId,
            currentUserId = currentUid,
            groupRepository = actualGroupRepo,
            socialRepository = actualSocialRepo,
            messages = state.messages,
            onBack = { showGroupDetail = false },
            onLeaveGroupSuccess = {
                showGroupDetail = false
                onBack()
            }
        )
        return
    }

    if (showDirectChatInfo && !state.isCurrentConversationGroup && state.currentConversationId != null) {
        DirectChatInfoScreen(
            conversationId = state.currentConversationId,
            peer = state.currentPeer,
            messages = state.messages,
            currentUid = currentUid,
            socialRepository = actualSocialRepo,
            onBack = { showDirectChatInfo = false },
            onDeleteConversation = {
                showDirectChatInfo = false
                onBack()
            },
        )
        return
    }

    var selectedMessageForMenu by remember { mutableStateOf<ChatMessage?>(null) }
    var recallingMessage by remember { mutableStateOf<ChatMessage?>(null) }
    var showAttachmentMenu by remember { mutableStateOf(false) }
    var activeNotice by remember { mutableStateOf<String?>(null) }
    var fullscreenImageUrl by remember { mutableStateOf<String?>(null) }

    var pendingCallType by remember { mutableStateOf<CallType?>(null) }
    val callPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { permissions ->
        val audioGranted = permissions[android.Manifest.permission.RECORD_AUDIO] == true
        val cameraGranted = permissions[android.Manifest.permission.CAMERA] == true
        val type = pendingCallType ?: CallType.AUDIO
        if (audioGranted && (type == CallType.AUDIO || cameraGranted)) {
            val peerUid = state.currentPeer?.uid.orEmpty()
            if (state.isCurrentConversationGroup || peerUid.isBlank()) {
                activeNotice = "Chỉ hỗ trợ gọi trực tiếp 1-1."
            } else {
                val calleeName = state.currentConversationTitle
                    ?: state.currentPeer?.displayName?.ifBlank { null }
                    ?: state.currentPeer?.username?.ifBlank { null }
                    ?: "Người dùng"
                onStartCall?.invoke(peerUid, calleeName, state.currentPeer?.avatarUrl, type)
            }
        } else {
            activeNotice = "Ứng dụng cần quyền Microphone & Camera để thực hiện cuộc gọi."
        }
        pendingCallType = null
    }

    // Launcher for image/file picker
    val imagePicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) {
            val name = uri.lastPathSegment?.substringAfterLast('/') ?: "image.jpg"
            val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: byteArrayOf()
            val type = context.contentResolver.getType(uri) ?: "image/jpeg"
            if (bytes.isNotEmpty()) {
                onAttachFile(AttachedFile(name, type, bytes))
                activeNotice = "Đã đính kèm ảnh: $name (${bytes.size / 1024} KB)"
            }
        }
    }
    val filePicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) {
            val name = uri.lastPathSegment?.substringAfterLast('/') ?: "document.pdf"
            val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: byteArrayOf()
            val type = context.contentResolver.getType(uri) ?: "application/octet-stream"
            if (bytes.isNotEmpty()) {
                onAttachFile(AttachedFile(name, type, bytes))
                activeNotice = "Đã đính kèm tệp: $name (${bytes.size / 1024} KB)"
            }
        }
    }

    val latestMessageId = state.messages.lastOrNull()?.id
    var initialPositioned by remember(state.currentConversationId) { mutableStateOf(false) }

    LaunchedEffect(state.currentConversationId, latestMessageId) {
        if (state.messages.isNotEmpty()) {
            val visibleEnd = listState.layoutInfo.visibleItemsInfo.maxOfOrNull { it.index }
            val wasNearBottom = visibleEnd == null || visibleEnd >= state.messages.lastIndex - 2
            if (!initialPositioned || wasNearBottom) {
                listState.animateScrollToItem(state.messages.lastIndex)
                initialPositioned = true
            }
        }
    }

    val peerName = state.currentConversationTitle
        ?: state.currentPeer?.displayName?.ifBlank { null }
        ?: state.currentPeer?.username?.ifBlank { null }
        ?: if (state.isCurrentConversationGroup) "Nhóm trò chuyện" else "Người dùng"

    val pinnedMessage = state.messages.lastOrNull { it.isPinned && !it.isRecalled }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = {
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .clickable {
                                if (state.isCurrentConversationGroup) showGroupDetail = true
                                else showDirectChatInfo = true
                            }
                            .padding(horizontal = 4.dp, vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(11.dp)
                    ) {
                        ChatFlowAvatarWithUrl(
                            avatarUrl = if (!state.isCurrentConversationGroup) state.currentPeer?.avatarUrl else null,
                            label = peerName,
                            size = 40.dp,
                            status = if (state.isCurrentConversationGroup) null else UserPresenceStatus.ONLINE
                        )
                        Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                            Text(
                                peerName,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                color = MaterialTheme.colorScheme.onBackground
                            )
                            Text(
                                if (state.peerTypingName != null) "Đang soạn tin nhắn..."
                                else if (state.isCurrentConversationGroup) "Nhấn để xem thông tin nhóm"
                                else "Đang hoạt động",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (state.peerTypingName != null) MaterialTheme.colorScheme.primary
                                else if (state.isCurrentConversationGroup) MaterialTheme.colorScheme.secondary
                                else ChatFlowTokens.statusOnline,
                                fontSize = 11.sp
                            )
                        }
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            Icons.AutoMirrored.Outlined.ArrowBack,
                            contentDescription = "Quay lại",
                            tint = MaterialTheme.colorScheme.onBackground
                        )
                    }
                },
                actions = {
                    if (state.isCurrentConversationGroup) {
                        IconButton(onClick = { showGroupDetail = true }) {
                            Icon(
                                Icons.Outlined.Info,
                                contentDescription = "Thông tin nhóm",
                                tint = MaterialTheme.colorScheme.onBackground
                            )
                        }
                    } else if (state.currentPeer != null) {
                        IconButton(onClick = {
                            pendingCallType = CallType.AUDIO
                            callPermissionLauncher.launch(arrayOf(android.Manifest.permission.RECORD_AUDIO))
                        }) {
                            Icon(
                                Icons.Outlined.Call,
                                contentDescription = "Gọi thoại",
                                tint = MaterialTheme.colorScheme.primary
                            )
                        }
                        IconButton(onClick = {
                            pendingCallType = CallType.VIDEO
                            callPermissionLauncher.launch(
                                arrayOf(
                                    android.Manifest.permission.RECORD_AUDIO,
                                    android.Manifest.permission.CAMERA
                                )
                            )
                        }) {
                            Icon(
                                Icons.Outlined.Videocam,
                                contentDescription = "Gọi video",
                                tint = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surface),
            )
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .imePadding()
        ) {
            // Pinned Message Banner
            if (pinnedMessage != null) {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    modifier = Modifier.fillMaxWidth().clickable {
                        val index = state.messages.indexOfFirst { it.id == pinnedMessage.id }
                        if (index >= 0) {
                            activeNotice = "Tin nhắn đã ghim: ${pinnedMessage.text}"
                        }
                    }
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(Icons.Outlined.PushPin, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(16.dp))
                        Text(
                            "Đã ghim: ${pinnedMessage.text}",
                            style = MaterialTheme.typography.bodySmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        IconButton(onClick = { onPin(pinnedMessage.id, false) }, modifier = Modifier.size(24.dp)) {
                            Icon(Icons.Outlined.Close, contentDescription = "Bỏ ghim", tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(14.dp))
                        }
                    }
                }
            }

            // Error Notice Banner
            state.error?.let {
                Box(Modifier.padding(horizontal = 16.dp, vertical = 6.dp)) {
                    ChatFlowNotice(it, isError = true)
                }
            }
            state.messageLoadError?.let {
                Box(Modifier.padding(horizontal = 16.dp, vertical = 6.dp)) {
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .background(MaterialTheme.colorScheme.errorContainer, RoundedCornerShape(ChatFlowTokens.radiusSmall))
                            .padding(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onErrorContainer)
                        TextButton(onClick = onRetry) { Text("Thử lại", color = MaterialTheme.colorScheme.error) }
                    }
                }
            }
            activeNotice?.let { notice ->
                Box(Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) {
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(ChatFlowTokens.radiusSmall))
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(notice, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurface, modifier = Modifier.weight(1f))
                        IconButton(onClick = { activeNotice = null }, modifier = Modifier.size(24.dp)) {
                            Icon(Icons.Outlined.Close, contentDescription = "Đóng", tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(16.dp))
                        }
                    }
                }
            }

            // Message List
            Box(Modifier.weight(1f)) {
                if (state.loading && state.messages.isEmpty()) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(color = MaterialTheme.colorScheme.primary, strokeWidth = 3.dp)
                    }
                } else if (state.messages.isEmpty()) {
                    ChatFlowEmptyState(
                        title = "Lời chào đầu tiên",
                        description = "Gửi tin nhắn để bắt đầu cuộc trò chuyện với $peerName!",
                        actionLabel = "Vẫy tay chào 👋",
                        onAction = {
                            onTextChange("Xin chào! 👋")
                            onSend()
                        },
                        modifier = Modifier.align(Alignment.Center)
                    )
                } else {
                    LazyColumn(
                        state = listState,
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        // Pagination / Load More Header
                        item {
                            Box(
                                Modifier.fillMaxWidth().padding(vertical = 4.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                if (state.isLoadingMore) {
                                    CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                                } else if (state.canLoadMore) {
                                    TextButton(
                                        onClick = onLoadMore,
                                        colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.onSurfaceVariant)
                                    ) {
                                        Icon(Icons.Outlined.Refresh, contentDescription = null, modifier = Modifier.size(14.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text("Xem tin nhắn cũ hơn", style = MaterialTheme.typography.labelSmall)
                                    }
                                } else {
                                    Text("Đã tải toàn bộ tin nhắn", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f))
                                }
                            }
                        }

                        itemsIndexed(state.messages, key = { _, item -> item.id }) { index, message ->
                            val callLog = message.callLog
                            if (message.messageType == MessageType.CALL_LOG && callLog != null) {
                                SystemCallLogMessage(
                                    callLog = callLog,
                                    currentUserId = currentUid,
                                    isGroup = state.isCurrentConversationGroup,
                                )
                                return@itemsIndexed
                            }

                            val outgoing = message.senderId == currentUid
                            val previousMsg = state.messages.getOrNull(index - 1)
                            val previousSender = if (previousMsg?.messageType == MessageType.CALL_LOG) null else previousMsg?.senderId
                            val continuesGroup = previousSender == message.senderId

                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(top = if (continuesGroup) 2.dp else 8.dp),
                                horizontalArrangement = if (outgoing) Arrangement.End else Arrangement.Start,
                                verticalAlignment = Alignment.Bottom,
                            ) {
                                if (!outgoing) {
                                    val bubbleAvatarLabel = if (state.isCurrentConversationGroup) {
                                        message.senderName ?: "TV"
                                    } else {
                                        peerName
                                    }
                                    if (!continuesGroup) {
                                        ChatFlowAvatarWithUrl(
                                            avatarUrl = message.senderAvatarUrl,
                                            label = bubbleAvatarLabel,
                                            size = 28.dp,
                                            modifier = Modifier.padding(bottom = 2.dp)
                                        )
                                        Spacer(Modifier.width(8.dp))
                                    } else {
                                        Spacer(Modifier.width(36.dp))
                                    }
                                }

                                val groupSenderName = if (state.isCurrentConversationGroup && !outgoing) {
                                    message.senderName ?: "Thành viên"
                                } else null

                                ChatFlowMessageBubble(
                                    text = message.text,
                                    timestampMillis = message.createdAtEpochMillis,
                                    outgoing = outgoing,
                                    continuesGroup = continuesGroup,
                                    deliveryStatus = MessageDeliveryStatus.READ,
                                    isEdited = message.isEdited,
                                    isRecalled = message.isRecalled,
                                    fileName = message.attachmentName,
                                    attachmentUrl = message.attachmentUrl,
                                    attachmentType = message.attachmentType,
                                    attachmentSize = message.attachmentSize,
                                    replyToText = message.replyToText,
                                    isPinned = message.isPinned,
                                    senderName = groupSenderName,
                                    onAttachmentClick = { url, fileName ->
                                        val effectiveName = fileName?.takeIf { it.isNotBlank() } ?: url.substringAfterLast('/')
                                        val isImage = effectiveName.endsWith(".jpg", ignoreCase = true) ||
                                                effectiveName.endsWith(".png", ignoreCase = true) ||
                                                effectiveName.endsWith(".jpeg", ignoreCase = true) ||
                                                effectiveName.endsWith(".webp", ignoreCase = true) ||
                                                effectiveName.endsWith(".gif", ignoreCase = true) ||
                                                (message.attachmentType?.startsWith("image/", ignoreCase = true) == true)

                                        if (isImage) {
                                            fullscreenImageUrl = url
                                        } else {
                                            coroutineScope.launch {
                                                activeNotice = "Đang tải xuống tệp $effectiveName..."
                                                val downloaded = withContext(Dispatchers.IO) {
                                                    runCatching {
                                                        val client = BackendApiClient(
                                                            BuildConfig.CHATFLOW_API_BASE_URL,
                                                            BackendSessionStore(context.applicationContext),
                                                        )
                                                        val response = client.getAttachmentBytes(url)
                                                        val destFile = File(context.cacheDir, effectiveName)
                                                        destFile.writeBytes(response.bytes)
                                                        destFile
                                                    }.getOrNull()
                                                }
                                                if (downloaded != null && downloaded.exists()) {
                                                    activeNotice = "Đã tải xong: ${downloaded.name} (${downloaded.length() / 1024} KB)"
                                                } else {
                                                    activeNotice = "Tải tệp thất bại (chờ máy chủ mở route tải). Nhấn để thử lại."
                                                }
                                            }
                                        }
                                    },
                                    onLongPress = {
                                        if (!message.isRecalled) {
                                            selectedMessageForMenu = message
                                        }
                                    }
                                )
                            }
                        }

                        // Peer typing indicator preview
                        if (state.peerTypingName != null) {
                            item {
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                                    horizontalArrangement = Arrangement.Start,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    ChatFlowTypingIndicator()
                                    Spacer(Modifier.width(8.dp))
                                    Text(
                                        "${state.peerTypingName} đang soạn tin...",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Replying Banner
            state.replyingTo?.let { replying ->
                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    shape = RoundedCornerShape(topStart = 12.dp, topEnd = 12.dp),
                    border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.5f))
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.AutoMirrored.Outlined.Reply, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                            Column {
                                Text("Đang trả lời tin nhắn", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                                Text(replying.text, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                        IconButton(onClick = onCancelReply) {
                            Icon(Icons.Outlined.Close, contentDescription = "Hủy trả lời", tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }

            // Inline Edit Mode Banner
            state.editingMessage?.let { editing ->
                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    shape = RoundedCornerShape(topStart = 12.dp, topEnd = 12.dp),
                    border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.5f))
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Outlined.Edit, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                            Column {
                                Text("Đang chỉnh sửa tin nhắn", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                                Text(editing.text, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                        IconButton(onClick = onCancelEdit) {
                            Icon(Icons.Outlined.Close, contentDescription = "Hủy chỉnh sửa", tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }

            // Attached File Preview Pill
            state.attachedFile?.let { attached ->
                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    shape = RoundedCornerShape(topStart = 12.dp, topEnd = 12.dp),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("Tệp đính kèm: ${attached.fileName} (${attached.bytes.size / 1024} KB)", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                        IconButton(onClick = { onAttachFile(null) }, modifier = Modifier.size(24.dp)) {
                            Icon(Icons.Outlined.Close, contentDescription = "Bỏ tệp", tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(16.dp))
                        }
                    }
                }
            }

            // Input Bar
            Surface(
                color = MaterialTheme.colorScheme.surface,
                tonalElevation = 2.dp,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    // Attachment button
                    IconButton(
                        onClick = { showAttachmentMenu = true },
                        modifier = Modifier.size(40.dp)
                    ) {
                        Icon(
                            Icons.Outlined.AddCircleOutline,
                            contentDescription = "Đính kèm",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(24.dp)
                        )
                    }

                    // Text Field
                    OutlinedTextField(
                        value = state.text,
                        onValueChange = onTextChange,
                        modifier = Modifier.weight(1f),
                        placeholder = {
                            Text(
                                if (state.editingMessage != null) "Cập nhật nội dung..." else "Nhập tin nhắn...",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        },
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = MaterialTheme.colorScheme.primary,
                            unfocusedBorderColor = Color.Transparent,
                            focusedContainerColor = MaterialTheme.colorScheme.surfaceVariant,
                            unfocusedContainerColor = MaterialTheme.colorScheme.surfaceVariant,
                            focusedTextColor = MaterialTheme.colorScheme.onSurface,
                            unfocusedTextColor = MaterialTheme.colorScheme.onSurface,
                        ),
                        shape = RoundedCornerShape(20.dp),
                        maxLines = 4,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                        keyboardActions = KeyboardActions(onSend = { onSend() })
                    )

                    // Send Button
                    val canSend = state.text.isNotBlank() || state.attachedFile != null
                    IconButton(
                        onClick = onSend,
                        enabled = canSend && !state.sending,
                        modifier = Modifier
                            .size(40.dp)
                            .background(
                                color = if (canSend) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant,
                                shape = CircleShape
                            )
                    ) {
                        if (state.sending) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                color = MaterialTheme.colorScheme.onPrimary,
                                strokeWidth = 2.dp
                            )
                        } else {
                            Icon(
                                Icons.AutoMirrored.Outlined.Send,
                                contentDescription = "Gửi",
                                tint = if (canSend) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            }
        }
    }

    // Message Long-press Context Menu Dialog
    selectedMessageForMenu?.let { message ->
        val isOutgoing = message.senderId == currentUid
        ChatFlowMessageContextMenu(
            isOutgoing = isOutgoing,
            onReply = { onReply(message) },
            onCopy = {
                val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                clipboard.setPrimaryClip(ClipData.newPlainText("chatflow_message", message.text))
                activeNotice = "Đã sao chép tin nhắn vào khay nhớ tạm."
            },
            onEdit = if (isOutgoing) {
                { onBeginEdit(message) }
            } else null,
            onPin = {
                onPin(message.id, !message.isPinned)
                activeNotice = if (message.isPinned) "Đã bỏ ghim tin nhắn." else "Đã ghim tin nhắn lên đầu."
            },
            isPinned = message.isPinned,
            onRecall = if (isOutgoing) {
                { recallingMessage = message }
            } else null,
            onDelete = {
                activeNotice = "Đã xóa tin nhắn trên thiết bị này."
            },
            onDismiss = { selectedMessageForMenu = null }
        )
    }

    // Recall Confirmation Dialog
    recallingMessage?.let { message ->
        AlertDialog(
            onDismissRequest = { recallingMessage = null },
            title = { Text("Thu hồi tin nhắn?", fontWeight = FontWeight.Bold) },
            text = { Text("Tin nhắn này sẽ được thu hồi đối với tất cả thành viên trong cuộc trò chuyện.") },
            confirmButton = {
                Button(
                    onClick = {
                        onRecall(message.id)
                        recallingMessage = null
                        activeNotice = "Đã gửi yêu cầu thu hồi tin nhắn."
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFF59E0B))
                ) {
                    Text("Thu hồi")
                }
            },
            dismissButton = {
                TextButton(onClick = { recallingMessage = null }) { Text("Hủy") }
            },
            containerColor = MaterialTheme.colorScheme.surface,
        )
    }

    // Attachment Menu Dialog
    if (showAttachmentMenu) {
        ChatFlowAttachmentMenu(
            onPickImage = {
                imagePicker.launch("image/*")
            },
            onPickFile = {
                filePicker.launch("*/*")
            },
            onDismiss = { showAttachmentMenu = false }
        )
    }

    // Fullscreen Attachment Image Viewer Dialog
    fullscreenImageUrl?.let { url ->
        FullscreenImageDialog(
            url = url,
            onDismiss = { fullscreenImageUrl = null }
        )
    }
}
