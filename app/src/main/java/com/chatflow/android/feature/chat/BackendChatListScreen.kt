package com.chatflow.android.feature.chat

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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Group
import androidx.compose.material.icons.outlined.PersonOutline
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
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
import com.chatflow.android.domain.chat.Conversation
import com.chatflow.android.domain.social.PublicProfile
import com.chatflow.android.ui.components.ChatFlowAvatar
import com.chatflow.android.ui.components.ChatFlowAvatarWithUrl
import com.chatflow.android.ui.components.ChatFlowBottomBar
import com.chatflow.android.ui.components.ChatFlowEmptyState
import com.chatflow.android.ui.components.ChatFlowNotice
import com.chatflow.android.ui.components.ChatFlowSearchField
import com.chatflow.android.ui.components.ChatFlowSectionHeading
import com.chatflow.android.ui.components.UserPresenceStatus
import com.chatflow.android.ui.theme.ChatFlowTokens
import java.text.DateFormat
import java.util.Date

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BackendChatListScreen(
    conversations: List<Pair<Conversation, PublicProfile?>>,
    friends: List<BackendFriend>,
    loading: Boolean,
    error: String?,
    onOpenConversation: (id: String, peer: PublicProfile?, title: String?, isGroup: Boolean) -> Unit,
    onOpenFriend: (PublicProfile) -> Unit,
    onCreateGroup: (name: String, description: String, memberIds: List<String>) -> Unit = { _, _, _ -> },
    onRefresh: () -> Unit,
    onBack: () -> Unit = {},
    onOpenProfile: () -> Unit,
    onOpenSocial: () -> Unit = onBack,
    onOpenNotifications: () -> Unit = {},
    unreadNotificationsCount: Int = 0,
    pendingRequestsCount: Int = 0,
) {
    var search by remember { mutableStateOf("") }
    var showNewChatDialog by remember { mutableStateOf(false) }

    val visibleConversations = remember(conversations, search) {
        conversations.filter { (conversation, peer) ->
            val query = search.trim()
            query.isBlank() || listOfNotNull(
                conversation.name,
                peer?.displayName,
                peer?.username,
                conversation.lastMessage
            ).any { it.contains(query, ignoreCase = true) }
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Surface(
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.primary.copy(alpha = 0.15f),
                            modifier = Modifier.size(38.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Text(
                                    "CF",
                                    fontWeight = FontWeight.Black,
                                    fontSize = 14.sp,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                        Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                            Text(
                                "Đoạn chat",
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onBackground
                            )
                            Text(
                                "${conversations.size} cuộc trò chuyện",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
            )
        },
        floatingActionButton = {
            FloatingActionButton(
                onClick = { showNewChatDialog = true },
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
                shape = CircleShape,
            ) {
                Icon(Icons.Outlined.Add, contentDescription = "Tạo cuộc trò chuyện mới")
            }
        },
        bottomBar = {
            ChatFlowBottomBar(
                selectedTab = 0,
                onSelectTab = { index ->
                    when (index) {
                        0 -> {} // Already on Chats
                        1 -> onOpenSocial()
                        2 -> onOpenNotifications()
                        3 -> onOpenProfile()
                    }
                },
                unreadChatsCount = conversations.count { it.first.unreadCount > 0 },
                pendingRequestsCount = pendingRequestsCount,
                unreadNotificationsCount = unreadNotificationsCount,
            )
        },
    ) { padding ->
        PullToRefreshBox(
            isRefreshing = loading,
            onRefresh = onRefresh,
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
        ) {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(horizontal = 18.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                if (error != null) {
                    item { ChatFlowNotice(error, isError = true) }
                }

                // Search Bar
                item {
                    ChatFlowSearchField(
                        value = search,
                        onValueChange = { search = it },
                        label = "Tìm kiếm tin nhắn, bạn bè, nhóm...",
                        modifier = Modifier.fillMaxWidth(),
                    )
                }

                // Active Friends / Contacts Horizontal Strip
                if (friends.isNotEmpty()) {
                    item {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                "Bạn bè đang hoạt động",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                letterSpacing = 0.5.sp
                            )
                            LazyRow(
                                horizontalArrangement = Arrangement.spacedBy(14.dp),
                                contentPadding = PaddingValues(vertical = 4.dp),
                            ) {
                                items(friends, key = { it.id }) { friend ->
                                    Column(
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(ChatFlowTokens.radiusMedium))
                                            .clickable {
                                                friend.toPublicProfile()?.let(onOpenFriend)
                                            }
                                            .padding(horizontal = 4.dp, vertical = 4.dp)
                                    ) {
                                        val status = UserPresenceStatus.fromString(friend.status)
                                        ChatFlowAvatarWithUrl(
                                            avatarUrl = friend.avatarUrl,
                                            label = friend.displayName ?: friend.username ?: "Bạn",
                                            size = 52.dp,
                                            status = status
                                        )
                                        Spacer(Modifier.height(5.dp))
                                        Text(
                                            text = (friend.displayName ?: friend.username ?: "").take(9),
                                            style = MaterialTheme.typography.bodySmall,
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.Medium,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // Section Header
                item {
                    ChatFlowSectionHeading(
                        title = "Gần đây",
                        supportingText = if (search.isNotBlank()) "Kết quả tìm kiếm cho \"$search\"" else null,
                    )
                }

                if (loading && conversations.isEmpty()) {
                    item {
                        Box(
                            Modifier
                                .fillMaxWidth()
                                .padding(vertical = 48.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            CircularProgressIndicator(
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(32.dp),
                                strokeWidth = 3.dp
                            )
                        }
                    }
                } else if (visibleConversations.isEmpty()) {
                    item {
                        ChatFlowEmptyState(
                            title = if (search.isBlank()) "Chưa có cuộc trò chuyện nào" else "Không tìm thấy kết quả",
                            description = if (search.isBlank()) "Bắt đầu nhắn tin với bạn bè hoặc tạo nhóm mới ngay bây giờ!" else "Thử tìm kiếm với tên hoặc từ khóa khác.",
                            actionLabel = if (search.isBlank()) "Bắt đầu trò chuyện" else "Xóa tìm kiếm",
                            onAction = if (search.isBlank()) { { showNewChatDialog = true } } else { { search = "" } },
                        )
                    }
                } else {
                    items(visibleConversations, key = { it.first.id }) { (conversation, peer) ->
                        val isGroup = conversation.isGroup
                        val title = if (isGroup) {
                            conversation.name ?: "Nhóm trò chuyện"
                        } else {
                            peer?.displayName ?: peer?.username ?: "Cuộc trò chuyện"
                        }

                        Card(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(ChatFlowTokens.radiusMedium))
                                .clickable {
                                    onOpenConversation(conversation.id, peer, title, isGroup)
                                },
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                            shape = RoundedCornerShape(ChatFlowTokens.radiusMedium),
                            border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)),
                        ) {
                            Row(
                                Modifier
                                    .fillMaxWidth()
                                    .padding(14.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                if (isGroup) {
                                    Surface(
                                        modifier = Modifier.size(50.dp),
                                        shape = CircleShape,
                                        color = MaterialTheme.colorScheme.secondaryContainer,
                                        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Icon(
                                                Icons.Outlined.Group,
                                                contentDescription = "Nhóm",
                                                tint = MaterialTheme.colorScheme.primary,
                                                modifier = Modifier.size(26.dp)
                                            )
                                        }
                                    }
                                } else {
                                    ChatFlowAvatarWithUrl(
                                        avatarUrl = peer?.avatarUrl,
                                        label = title,
                                        size = 50.dp,
                                        status = UserPresenceStatus.ONLINE,
                                    )
                                }
                                Spacer(Modifier.width(13.dp))
                                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                                            modifier = Modifier.weight(1f, fill = false)
                                        ) {
                                            Text(
                                                text = title,
                                                style = MaterialTheme.typography.titleMedium,
                                                fontWeight = if (conversation.unreadCount > 0) FontWeight.Bold else FontWeight.SemiBold,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                color = MaterialTheme.colorScheme.onSurface
                                            )
                                            if (isGroup) {
                                                Surface(
                                                    shape = RoundedCornerShape(ChatFlowTokens.radiusPill),
                                                    color = MaterialTheme.colorScheme.primary.copy(alpha = 0.15f),
                                                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp)
                                                ) {
                                                    Text(
                                                        "Nhóm",
                                                        style = MaterialTheme.typography.labelSmall,
                                                        fontSize = 10.sp,
                                                        color = MaterialTheme.colorScheme.primary,
                                                        modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp)
                                                    )
                                                }
                                            }
                                        }
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            val timestamp = conversation.updatedAtEpochMillis ?: conversation.createdAtEpochMillis
                                            if (timestamp != null) {
                                                Text(
                                                    DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(timestamp)),
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = if (conversation.unreadCount > 0) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                                    fontWeight = if (conversation.unreadCount > 0) FontWeight.Bold else FontWeight.Normal,
                                                    fontSize = 11.sp,
                                                )
                                            }
                                            if (conversation.unreadCount > 0) {
                                                Surface(
                                                    shape = CircleShape,
                                                    color = MaterialTheme.colorScheme.primary,
                                                ) {
                                                    Text(
                                                        text = "${conversation.unreadCount}",
                                                        style = MaterialTheme.typography.labelSmall,
                                                        fontWeight = FontWeight.Bold,
                                                        color = MaterialTheme.colorScheme.onPrimary,
                                                        fontSize = 10.sp,
                                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                                    )
                                                }
                                            }
                                        }
                                    }
                                    Text(
                                        text = if (conversation.lastMessage.isBlank()) {
                                            if (isGroup) "Chưa có tin nhắn trong nhóm" else "Chưa có tin nhắn"
                                        } else {
                                            conversation.lastMessage
                                        },
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = if (conversation.unreadCount > 0) FontWeight.SemiBold else FontWeight.Normal,
                                        color = if (conversation.unreadCount > 0) MaterialTheme.colorScheme.onSurface else if (conversation.lastMessage.isBlank()) MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f) else MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    // New Chat / Group Dialog
    if (showNewChatDialog) {
        var selectedDialogTab by remember { mutableStateOf(0) }
        var groupName by remember { mutableStateOf("") }
        var groupDesc by remember { mutableStateOf("") }
        var selectedFriendIds by remember { mutableStateOf(setOf<String>()) }
        var groupError by remember { mutableStateOf<String?>(null) }

        AlertDialog(
            onDismissRequest = { showNewChatDialog = false },
            title = {
                Text(
                    "Cuộc trò chuyện mới",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    TabRow(selectedTabIndex = selectedDialogTab) {
                        Tab(
                            selected = selectedDialogTab == 0,
                            onClick = { selectedDialogTab = 0 },
                            text = { Text("Nhắn tin bạn bè", fontSize = 13.sp) },
                            icon = { Icon(Icons.Outlined.PersonOutline, contentDescription = null, modifier = Modifier.size(18.dp)) }
                        )
                        Tab(
                            selected = selectedDialogTab == 1,
                            onClick = { selectedDialogTab = 1 },
                            text = { Text("Tạo nhóm", fontSize = 13.sp) },
                            icon = { Icon(Icons.Outlined.Group, contentDescription = null, modifier = Modifier.size(18.dp)) }
                        )
                    }

                    if (selectedDialogTab == 0) {
                        if (friends.isEmpty()) {
                            Text(
                                "Bạn chưa có bạn bè trong danh sách. Hãy vào mục Bạn bè để tìm kiếm và gửi lời mời kết bạn!",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(vertical = 12.dp)
                            )
                        } else {
                            LazyColumn(
                                modifier = Modifier.height(260.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                items(friends, key = { it.id }) { friend ->
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(8.dp))
                                            .clickable {
                                                showNewChatDialog = false
                                                friend.toPublicProfile()?.let(onOpenFriend)
                                            }
                                            .padding(8.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        ChatFlowAvatar(
                                            label = friend.displayName ?: friend.username ?: "Bạn",
                                            size = 40.dp
                                        )
                                        Column {
                                            Text(
                                                friend.displayName ?: friend.username ?: "Bạn bè",
                                                fontWeight = FontWeight.SemiBold,
                                                style = MaterialTheme.typography.bodyMedium
                                            )
                                            if (friend.username != null) {
                                                Text(
                                                    "@${friend.username}",
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    } else {
                        // Create Group Tab
                        Column(
                            modifier = Modifier.height(290.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            if (groupError != null) {
                                Text(groupError!!, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                            }
                            OutlinedTextField(
                                value = groupName,
                                onValueChange = { groupName = it; groupError = null },
                                label = { Text("Tên nhóm *") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(ChatFlowTokens.radiusMedium),
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedContainerColor = MaterialTheme.colorScheme.surfaceVariant,
                                    unfocusedContainerColor = MaterialTheme.colorScheme.surfaceVariant,
                                )
                            )
                            OutlinedTextField(
                                value = groupDesc,
                                onValueChange = { groupDesc = it },
                                label = { Text("Mô tả nhóm (tùy chọn)") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(ChatFlowTokens.radiusMedium),
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedContainerColor = MaterialTheme.colorScheme.surfaceVariant,
                                    unfocusedContainerColor = MaterialTheme.colorScheme.surfaceVariant,
                                )
                            )
                            Text(
                                "Chọn thành viên:",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold
                            )
                            if (friends.isEmpty()) {
                                Text(
                                    "Chưa có bạn bè để thêm vào nhóm.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            } else {
                                LazyColumn(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    items(friends, key = { it.id }) { friend ->
                                        val isSelected = friend.id in selectedFriendIds
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clip(RoundedCornerShape(8.dp))
                                                .clickable {
                                                    selectedFriendIds = if (isSelected) {
                                                        selectedFriendIds - friend.id
                                                    } else {
                                                        selectedFriendIds + friend.id
                                                    }
                                                }
                                                .background(if (isSelected) MaterialTheme.colorScheme.primary.copy(alpha = 0.12f) else Color.Transparent)
                                                .padding(6.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                                        ) {
                                            ChatFlowAvatar(
                                                label = friend.displayName ?: friend.username ?: "Bạn",
                                                size = 32.dp
                                            )
                                            Text(
                                                friend.displayName ?: friend.username ?: "Bạn bè",
                                                style = MaterialTheme.typography.bodyMedium,
                                                modifier = Modifier.weight(1f)
                                            )
                                            if (isSelected) {
                                                Icon(
                                                    Icons.Outlined.Check,
                                                    contentDescription = "Đã chọn",
                                                    tint = MaterialTheme.colorScheme.primary,
                                                    modifier = Modifier.size(18.dp)
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                if (selectedDialogTab == 0) {
                    if (friends.isEmpty()) {
                        TextButton(onClick = {
                            showNewChatDialog = false
                            onOpenSocial()
                        }) {
                            Text("Tìm bạn bè")
                        }
                    } else {
                        TextButton(onClick = { showNewChatDialog = false }) {
                            Text("Đóng")
                        }
                    }
                } else {
                    Button(
                        onClick = {
                            if (groupName.trim().isBlank()) {
                                groupError = "Vui lòng nhập tên nhóm."
                                return@Button
                            }
                            onCreateGroup(groupName.trim(), groupDesc.trim(), selectedFriendIds.toList())
                            showNewChatDialog = false
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
                        shape = RoundedCornerShape(ChatFlowTokens.radiusMedium)
                    ) {
                        Text("Tạo nhóm", fontWeight = FontWeight.Bold)
                    }
                }
            },
            dismissButton = {
                if (selectedDialogTab == 1) {
                    TextButton(onClick = { showNewChatDialog = false }) {
                        Text("Hủy")
                    }
                }
            },
            containerColor = MaterialTheme.colorScheme.surface,
        )
    }
}
