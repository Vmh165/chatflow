package com.chatflow.android.feature.chat

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Block
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.ScrollableTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.chatflow.android.ChatFlowApplication
import com.chatflow.android.data.backend.BackendConversationRepository
import com.chatflow.android.data.backend.BackendSocialRepository
import com.chatflow.android.domain.chat.ChatMessage
import com.chatflow.android.domain.social.PublicProfile
import com.chatflow.android.ui.components.ChatFlowAvatarWithUrl
import com.chatflow.android.ui.components.ChatFlowNotice
import com.chatflow.android.ui.components.FullscreenImageDialog
import com.chatflow.android.ui.components.UserPresenceStatus
import com.chatflow.android.ui.theme.ChatFlowTokens
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DirectChatInfoScreen(
    conversationId: String,
    peer: PublicProfile?,
    messages: List<ChatMessage>,
    currentUid: String,
    socialRepository: BackendSocialRepository?,
    onBack: () -> Unit,
    onDeleteConversation: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    val conversationRepository = remember(context) {
        (context.applicationContext as? ChatFlowApplication)?.conversationRepository
            as? BackendConversationRepository
    }

    val actualSocialRepo = remember(context, socialRepository) {
        socialRepository ?: (context.applicationContext as? ChatFlowApplication)?.backendSocialRepository
    }

    var selectedTab by rememberSaveable { mutableStateOf(0) }
    var fullscreenImageUrl by remember { mutableStateOf<String?>(null) }
    var noticeMsg by remember { mutableStateOf<String?>(null) }
    var noticeIsError by remember { mutableStateOf(false) }
    var showBlockDialog by remember { mutableStateOf(false) }
    var showDeleteDialog by remember { mutableStateOf(false) }
    var isLoading by remember { mutableStateOf(false) }

    // Partition messages into media and docs
    val mediaMessages = remember(messages) { messages.filter { it.isMediaItem() } }
    val docMessages = remember(messages) { messages.filter { it.isDocItem() } }

    val tabs = listOf("Thông tin", "Ảnh & Video", "Tài liệu")

    if (fullscreenImageUrl != null) {
        FullscreenImageDialog(url = fullscreenImageUrl!!, onDismiss = { fullscreenImageUrl = null })
    }

    if (showBlockDialog && peer != null) {
        AlertDialog(
            onDismissRequest = { showBlockDialog = false },
            title = { Text("Chặn người dùng") },
            text = {
                Text(
                    "Sau khi chặn, bạn sẽ không nhận được tin nhắn từ ${peer.displayName.ifBlank { peer.username }}. " +
                    "Người này cũng sẽ không thể gửi tin nhắn cho bạn."
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showBlockDialog = false
                        isLoading = true
                        scope.launch {
                            runCatching { actualSocialRepo?.blockUser(peer.uid) }
                                .onSuccess {
                                    noticeMsg = "Đã chặn ${peer.displayName.ifBlank { peer.username }}"
                                    noticeIsError = false
                                }
                                .onFailure {
                                    noticeMsg = "Không thể chặn người dùng: ${it.message}"
                                    noticeIsError = true
                                }
                            isLoading = false
                        }
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error
                    )
                ) {
                    Text("Chặn")
                }
            },
            dismissButton = {
                TextButton(onClick = { showBlockDialog = false }) { Text("Hủy") }
            }
        )
    }

    if (showDeleteDialog) {
        AlertDialog(
            onDismissRequest = { showDeleteDialog = false },
            title = { Text("Xóa đoạn chat") },
            text = {
                Text(
                    "Xóa đoạn chat này sẽ xóa toàn bộ lịch sử tin nhắn ở phía bạn. " +
                    "Người kia vẫn giữ nguyên cuộc trò chuyện."
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showDeleteDialog = false
                        isLoading = true
                        scope.launch {
                            runCatching {
                                conversationRepository?.deleteConversation(conversationId) ?: false
                            }
                                .onSuccess { success ->
                                    if (success) {
                                        onDeleteConversation()
                                    } else {
                                        noticeMsg = "Không thể xóa cuộc trò chuyện lúc này."
                                        noticeIsError = true
                                    }
                                }
                                .onFailure {
                                    noticeMsg = "Lỗi khi xóa: ${it.message}"
                                    noticeIsError = true
                                }
                            isLoading = false
                        }
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error
                    )
                ) {
                    Text("Xóa")
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteDialog = false }) { Text("Hủy") }
            }
        )
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        "Thông tin cuộc trò chuyện",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onBackground
                    )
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
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surface),
            )
        },
        modifier = modifier,
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
        ) {
            // Notice banner
            noticeMsg?.let { msg ->
                ChatFlowNotice(msg, isError = noticeIsError)
            }

            // Tab row
            ScrollableTabRow(
                selectedTabIndex = selectedTab,
                containerColor = MaterialTheme.colorScheme.surface,
                contentColor = MaterialTheme.colorScheme.primary,
            ) {
                tabs.forEachIndexed { index, label ->
                    Tab(
                        selected = selectedTab == index,
                        onClick = { selectedTab = index },
                        text = {
                            Text(
                                label,
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = if (selectedTab == index) FontWeight.Bold else FontWeight.Normal
                            )
                        }
                    )
                }
            }

            HorizontalDivider()

            when (selectedTab) {
                0 -> {
                    // Info tab
                    DirectChatInfoContent(
                        peer = peer,
                        onBlockClick = { showBlockDialog = true },
                        onDeleteClick = { showDeleteDialog = true },
                    )
                }
                1 -> {
                    // Media tab
                    ChatSharedMediaTab(
                        mediaMessages = mediaMessages,
                        isLoading = false,
                        canLoadMore = false,
                        onLoadMore = {},
                        onImageClick = { url -> fullscreenImageUrl = url },
                        modifier = Modifier.fillMaxSize(),
                    )
                }
                2 -> {
                    // Documents tab
                    ChatSharedFilesTab(
                        fileMessages = docMessages,
                        isLoading = false,
                        canLoadMore = false,
                        onLoadMore = {},
                        onFileClick = { msg ->
                            // Open URL in browser for download
                        },
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }
        }
    }
}

@Composable
private fun DirectChatInfoContent(
    peer: PublicProfile?,
    onBlockClick: () -> Unit,
    onDeleteClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Spacer(Modifier.height(8.dp))

        // Profile card
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            shape = RoundedCornerShape(ChatFlowTokens.radiusMedium),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(20.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                ChatFlowAvatarWithUrl(
                    avatarUrl = peer?.avatarUrl,
                    label = peer?.displayName ?: peer?.username ?: "?",
                    size = 80.dp,
                    status = UserPresenceStatus.ONLINE,
                )

                Text(
                    text = peer?.displayName?.ifBlank { null } ?: peer?.username ?: "Người dùng",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                    textAlign = TextAlign.Center,
                )

                peer?.username?.let { username ->
                    Text(
                        text = "@$username",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                    )
                }
            }
        }

        HorizontalDivider()

        // Action buttons
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            OutlinedButton(
                onClick = onBlockClick,
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(ChatFlowTokens.radiusMedium),
                colors = ButtonDefaults.outlinedButtonColors(
                    contentColor = MaterialTheme.colorScheme.error,
                ),
            ) {
                Icon(
                    Icons.Outlined.Block,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(Modifier.width(8.dp))
                Text("Chặn người dùng")
            }

            Button(
                onClick = onDeleteClick,
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(ChatFlowTokens.radiusMedium),
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.errorContainer,
                    contentColor = MaterialTheme.colorScheme.onErrorContainer,
                ),
            ) {
                Icon(
                    Icons.Outlined.Delete,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(Modifier.width(8.dp))
                Text("Xóa đoạn chat phía bạn")
            }
        }
    }
}
