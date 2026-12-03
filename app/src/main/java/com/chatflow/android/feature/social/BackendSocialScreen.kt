package com.chatflow.android.feature.social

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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Logout
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Group
import androidx.compose.material.icons.outlined.Mail
import androidx.compose.material.icons.outlined.PersonAdd
import androidx.compose.material.icons.outlined.PersonRemove
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.chatflow.android.data.backend.BackendFriend
import com.chatflow.android.data.backend.BackendFriendRequest
import com.chatflow.android.domain.auth.ChatUser
import com.chatflow.android.ui.components.ChatFlowAvatar
import com.chatflow.android.ui.components.ChatFlowAvatarWithUrl
import com.chatflow.android.ui.components.ChatFlowBottomBar
import com.chatflow.android.ui.components.ChatFlowEmptyState
import com.chatflow.android.ui.components.ChatFlowNotice
import com.chatflow.android.ui.components.ChatFlowSearchField
import com.chatflow.android.ui.components.ChatFlowSectionHeading
import com.chatflow.android.ui.components.UserPresenceStatus
import com.chatflow.android.ui.theme.ChatFlowTokens

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BackendSocialScreen(
    user: ChatUser,
    state: BackendSocialUiState,
    onQueryChange: (String) -> Unit,
    onRefresh: () -> Unit,
    onSendRequest: (String) -> Unit,
    onAccept: (String) -> Unit,
    onReject: (String) -> Unit,
    onCancel: (String) -> Unit,
    onRemoveFriend: (String) -> Unit,
    onOpenChat: (BackendFriend) -> Unit,
    onOpenChats: () -> Unit,
    onOpenProfile: () -> Unit,
    onOpenNotifications: () -> Unit = {},
    unreadNotificationsCount: Int = 0,
    unreadChatsCount: Int = 0,
    modifier: Modifier = Modifier,
) {
    var selectedSubTab by remember { mutableIntStateOf(0) } // 0: Bạn bè, 1: Lời mời, 2: Tìm kiếm
    var friendToRemove by remember { mutableStateOf<BackendFriend?>(null) }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = {
                    Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                        Text(
                            "Bạn bè & Kết nối",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onBackground
                        )
                        Text(
                            "${state.friends.size} người bạn",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                },
                actions = {
                    IconButton(onClick = onRefresh) {
                        Icon(
                            Icons.Outlined.Refresh,
                            contentDescription = "Làm mới",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surface),
            )
        },
        bottomBar = {
            ChatFlowBottomBar(
                selectedTab = 1,
                onSelectTab = { index ->
                    when (index) {
                        0 -> onOpenChats()
                        1 -> {} // Already on Friends
                        2 -> onOpenNotifications()
                        3 -> onOpenProfile()
                    }
                },
                pendingRequestsCount = state.incoming.size,
                unreadNotificationsCount = unreadNotificationsCount,
                unreadChatsCount = unreadChatsCount,
            )
        },
        modifier = modifier
    ) { padding ->
        PullToRefreshBox(
            isRefreshing = state.loading,
            onRefresh = onRefresh,
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
        ) {
            Column(
                modifier = Modifier.fillMaxSize()
            ) {
            // Notices
            state.error?.let {
                Box(Modifier.padding(horizontal = 16.dp, vertical = 6.dp)) {
                    ChatFlowNotice(it, isError = true)
                }
            }
            state.info?.let {
                Box(Modifier.padding(horizontal = 16.dp, vertical = 6.dp)) {
                    ChatFlowNotice(it, isError = false)
                }
            }

            // Segmented Control Tabs (Bạn bè | Lời mời | Tìm kiếm)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 10.dp)
                    .clip(RoundedCornerShape(ChatFlowTokens.radiusPill))
                    .background(MaterialTheme.colorScheme.surfaceVariant)
                    .padding(3.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                val tabs = listOf(
                    "Bạn bè (${state.friends.size})",
                    "Lời mời (${state.incoming.size})",
                    "Tìm người"
                )
                tabs.forEachIndexed { index, label ->
                    val isSelected = selectedSubTab == index
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(ChatFlowTokens.radiusPill))
                            .background(if (isSelected) MaterialTheme.colorScheme.primary else Color.Transparent)
                            .clickable { selectedSubTab = index }
                            .padding(vertical = 8.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            label,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                            color = if (isSelected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            // Tab Content
            when (selectedSubTab) {
                0 -> FriendsTab(
                    friends = state.friends,
                    busyIds = state.busyIds,
                    onOpenChat = onOpenChat,
                    onPromptRemove = { friendToRemove = it },
                    onGoToSearch = { selectedSubTab = 2 }
                )
                1 -> RequestsTab(
                    incoming = state.incoming,
                    outgoing = state.outgoing,
                    busyIds = state.busyIds,
                    onAccept = onAccept,
                    onReject = onReject,
                    onCancel = onCancel
                )
                2 -> SearchTab(
                    query = state.query,
                    loading = state.searchLoading,
                    results = state.searchResults,
                    error = state.searchError,
                    busyIds = state.busyIds,
                    friends = state.friends,
                    incoming = state.incoming,
                    outgoing = state.outgoing,
                    currentUserId = user.uid,
                    onQueryChange = onQueryChange,
                    onSendRequest = onSendRequest,
                    onAccept = onAccept,
                    onReject = onReject,
                    onCancel = onCancel,
                    onOpenChatWithFriend = onOpenChat,
                )
            }
        }
    }
}

    // Unfriend Confirmation Dialog
    friendToRemove?.let { friend ->
        AlertDialog(
            onDismissRequest = { friendToRemove = null },
            title = { Text("Hủy kết bạn?", fontWeight = FontWeight.Bold) },
            text = { Text("Bạn có chắc chắn muốn hủy kết bạn với ${friend.displayName ?: friend.username} không?") },
            confirmButton = {
                TextButton(onClick = {
                    onRemoveFriend(friend.id)
                    friendToRemove = null
                }) {
                    Text("Hủy kết bạn", color = MaterialTheme.colorScheme.error, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { friendToRemove = null }) { Text("Đóng") }
            },
            containerColor = MaterialTheme.colorScheme.surface,
        )
    }
}

@Composable
private fun FriendsTab(
    friends: List<BackendFriend>,
    busyIds: Set<String>,
    onOpenChat: (BackendFriend) -> Unit,
    onPromptRemove: (BackendFriend) -> Unit,
    onGoToSearch: () -> Unit,
) {
    if (friends.isEmpty()) {
        ChatFlowEmptyState(
            title = "Chưa có bạn bè",
            description = "Tìm kiếm người dùng và gửi lời mời kết bạn để cùng trò chuyện!",
            actionLabel = "Tìm bạn mới",
            onAction = onGoToSearch,
            icon = Icons.Outlined.Group,
        )
    } else {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            items(friends, key = { it.id }) { friend ->
                val name = friend.displayName?.ifBlank { null } ?: friend.username ?: "Người dùng"
                val status = UserPresenceStatus.fromString(friend.status)

                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    shape = RoundedCornerShape(ChatFlowTokens.radiusMedium),
                    border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        ChatFlowAvatarWithUrl(avatarUrl = friend.avatarUrl, label = name, size = 46.dp, status = status)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(name, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.titleMedium)
                            if (friend.username != null) {
                                Text("@${friend.username}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                        // Actions
                        Button(
                            onClick = { onOpenChat(friend) },
                            shape = RoundedCornerShape(ChatFlowTokens.radiusPill),
                            colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primaryContainer, contentColor = MaterialTheme.colorScheme.onPrimaryContainer),
                            modifier = Modifier.height(36.dp)
                        ) {
                            Text("Nhắn tin", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }
                        IconButton(
                            onClick = { onPromptRemove(friend) },
                            enabled = friend.id !in busyIds
                        ) {
                            Icon(Icons.Outlined.PersonRemove, contentDescription = "Hủy kết bạn", tint = MaterialTheme.colorScheme.error)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun RequestsTab(
    incoming: List<BackendFriendRequest>,
    outgoing: List<BackendFriendRequest>,
    busyIds: Set<String>,
    onAccept: (String) -> Unit,
    onReject: (String) -> Unit,
    onCancel: (String) -> Unit,
) {
    if (incoming.isEmpty() && outgoing.isEmpty()) {
        ChatFlowEmptyState(
            title = "Không có lời mời nào",
            description = "Khi có ai đó gửi lời mời kết bạn, bạn sẽ thấy ở đây.",
            icon = Icons.Outlined.Mail,
        )
    } else {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            if (incoming.isNotEmpty()) {
                item {
                    ChatFlowSectionHeading(title = "Lời mời đã nhận (${incoming.size})")
                }
                items(incoming, key = { it.id }) { request ->
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        shape = RoundedCornerShape(ChatFlowTokens.radiusMedium),
                        border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            ChatFlowAvatarWithUrl(avatarUrl = request.senderAvatarUrl, label = request.senderName, size = 42.dp)
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text(request.senderName, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.bodyMedium)
                                Text(if (!request.senderUsername.isNullOrBlank()) "@${request.senderUsername} • Đang chờ phản hồi" else "Đang chờ phản hồi", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                Button(
                                    onClick = { onAccept(request.id) },
                                    enabled = request.id !in busyIds,
                                    shape = RoundedCornerShape(ChatFlowTokens.radiusPill),
                                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
                                    modifier = Modifier.height(34.dp)
                                ) {
                                    Text("Chấp nhận", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                }
                                OutlinedButton(
                                    onClick = { onReject(request.id) },
                                    enabled = request.id !in busyIds,
                                    shape = RoundedCornerShape(ChatFlowTokens.radiusPill),
                                    modifier = Modifier.height(34.dp)
                                ) {
                                    Text("Từ chối", fontSize = 11.sp)
                                }
                            }
                        }
                    }
                }
            }

            if (outgoing.isNotEmpty()) {
                item {
                    ChatFlowSectionHeading(title = "Lời mời đã gửi (${outgoing.size})")
                }
                items(outgoing, key = { it.id }) { request ->
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f)),
                        shape = RoundedCornerShape(ChatFlowTokens.radiusMedium),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            ChatFlowAvatarWithUrl(avatarUrl = request.receiverAvatarUrl, label = request.receiverName, size = 40.dp)
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text(request.receiverName, fontWeight = FontWeight.Medium, style = MaterialTheme.typography.bodyMedium)
                                Text(if (!request.receiverUsername.isNullOrBlank()) "@${request.receiverUsername} • Đang chờ đối phương chấp nhận" else "Đang chờ đối phương chấp nhận", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            TextButton(
                                onClick = { onCancel(request.id) },
                                enabled = request.id !in busyIds,
                            ) {
                                Text("Hủy", color = MaterialTheme.colorScheme.error)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SearchTab(
    query: String,
    loading: Boolean,
    results: List<com.chatflow.android.data.backend.BackendSearchUser>,
    error: String?,
    busyIds: Set<String>,
    friends: List<BackendFriend>,
    incoming: List<BackendFriendRequest>,
    outgoing: List<BackendFriendRequest>,
    currentUserId: String,
    onQueryChange: (String) -> Unit,
    onSendRequest: (String) -> Unit,
    onAccept: (String) -> Unit,
    onReject: (String) -> Unit,
    onCancel: (String) -> Unit,
    onOpenChatWithFriend: (BackendFriend) -> Unit,
) {
    Column(
        Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp)
    ) {
        ChatFlowSearchField(
            value = query,
            onValueChange = onQueryChange,
            label = "Tìm kiếm theo username...",
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(Modifier.height(12.dp))

        if (error != null) {
            ChatFlowNotice(error, isError = true)
            Spacer(Modifier.height(10.dp))
        }

        if (loading) {
            Box(Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = MaterialTheme.colorScheme.primary, strokeWidth = 3.dp)
            }
        } else if (results.isEmpty() && query.isNotBlank()) {
            ChatFlowEmptyState(
                title = "Không tìm thấy người dùng",
                description = "Hãy thử tìm với tên đăng nhập (username) chính xác hơn.",
                icon = Icons.Outlined.Search
            )
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(results, key = { it.id }) { user ->
                    val name = user.displayName ?: user.username ?: "Người dùng"
                    val isSelf = user.id == currentUserId
                    val existingFriend = friends.firstOrNull { it.id == user.id }
                    val outgoingReq = outgoing.firstOrNull { it.receiverId == user.id }
                    val incomingReq = incoming.firstOrNull { it.senderId == user.id }

                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        shape = RoundedCornerShape(ChatFlowTokens.radiusMedium),
                        border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            ChatFlowAvatarWithUrl(avatarUrl = user.avatarUrl, label = name, size = 44.dp)
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text(name, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.bodyLarge)
                                if (user.username != null) {
                                    Text("@${user.username}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }

                            when {
                                isSelf -> {
                                    Surface(
                                        shape = RoundedCornerShape(ChatFlowTokens.radiusPill),
                                        color = MaterialTheme.colorScheme.surfaceVariant,
                                        modifier = Modifier.height(32.dp)
                                    ) {
                                        Box(
                                            contentAlignment = Alignment.Center,
                                            modifier = Modifier.padding(horizontal = 12.dp)
                                        ) {
                                            Text("(Bạn)", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        }
                                    }
                                }
                                existingFriend != null -> {
                                    Row(
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Surface(
                                            shape = RoundedCornerShape(ChatFlowTokens.radiusPill),
                                            color = MaterialTheme.colorScheme.primary.copy(alpha = 0.12f),
                                            modifier = Modifier.height(34.dp)
                                        ) {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                modifier = Modifier.padding(horizontal = 8.dp)
                                            ) {
                                                Icon(
                                                    Icons.Outlined.Check,
                                                    contentDescription = null,
                                                    tint = MaterialTheme.colorScheme.primary,
                                                    modifier = Modifier.size(14.dp)
                                                )
                                                Spacer(Modifier.width(4.dp))
                                                Text(
                                                    "Bạn bè",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    fontWeight = FontWeight.Bold,
                                                    color = MaterialTheme.colorScheme.primary
                                                )
                                            }
                                        }
                                        Button(
                                            onClick = { onOpenChatWithFriend(existingFriend) },
                                            shape = RoundedCornerShape(ChatFlowTokens.radiusPill),
                                            colors = ButtonDefaults.buttonColors(
                                                containerColor = MaterialTheme.colorScheme.primaryContainer,
                                                contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                                            ),
                                            modifier = Modifier.height(34.dp)
                                        ) {
                                            Text("Nhắn tin", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                        }
                                    }
                                }
                                outgoingReq != null -> {
                                    Row(
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            "Đã gửi",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        OutlinedButton(
                                            onClick = { onCancel(outgoingReq.id) },
                                            enabled = outgoingReq.id !in busyIds,
                                            shape = RoundedCornerShape(ChatFlowTokens.radiusPill),
                                            modifier = Modifier.height(34.dp)
                                        ) {
                                            Text("Hủy", fontSize = 11.sp, color = MaterialTheme.colorScheme.error)
                                        }
                                    }
                                }
                                incomingReq != null -> {
                                    Row(
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Button(
                                            onClick = { onAccept(incomingReq.id) },
                                            enabled = incomingReq.id !in busyIds,
                                            shape = RoundedCornerShape(ChatFlowTokens.radiusPill),
                                            colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
                                            modifier = Modifier.height(34.dp)
                                        ) {
                                            Text("Chấp nhận", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                        }
                                        OutlinedButton(
                                            onClick = { onReject(incomingReq.id) },
                                            enabled = incomingReq.id !in busyIds,
                                            shape = RoundedCornerShape(ChatFlowTokens.radiusPill),
                                            modifier = Modifier.height(34.dp)
                                        ) {
                                            Text("Từ chối", fontSize = 11.sp)
                                        }
                                    }
                                }
                                else -> {
                                    Button(
                                        onClick = { onSendRequest(user.id) },
                                        enabled = user.id !in busyIds,
                                        shape = RoundedCornerShape(ChatFlowTokens.radiusPill),
                                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
                                        modifier = Modifier.height(36.dp)
                                    ) {
                                        Icon(Icons.Outlined.PersonAdd, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text("Kết bạn", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
