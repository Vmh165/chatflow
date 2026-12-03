package com.chatflow.android.feature.groups

import androidx.compose.foundation.background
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
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.automirrored.outlined.ExitToApp
import androidx.compose.material.icons.outlined.Group
import androidx.compose.material.icons.outlined.GroupAdd
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.PersonAdd
import androidx.compose.material.icons.outlined.PersonRemove
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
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
import com.chatflow.android.data.backend.BackendGroupRepository
import com.chatflow.android.domain.group.GroupChat
import com.chatflow.android.domain.group.GroupMember
import com.chatflow.android.domain.group.GroupRole
import com.chatflow.android.ui.components.ChatFlowAvatar
import com.chatflow.android.ui.components.ChatFlowBottomBar
import com.chatflow.android.ui.components.ChatFlowEmptyState
import com.chatflow.android.ui.components.ChatFlowNotice
import com.chatflow.android.ui.theme.ChatFlowTokens
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BackendGroupsScreen(
    currentUserId: String = "",
    friends: List<BackendFriend>,
    groupRepository: BackendGroupRepository? = null,
    onOpenChats: () -> Unit,
    onOpenSocial: () -> Unit,
    onOpenProfile: () -> Unit,
    onOpenGroupChat: (String) -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val coroutineScope = rememberCoroutineScope()
    var groups by remember {
        mutableStateOf(
            listOf(
                GroupChat(
                    id = "g_project",
                    name = "Nhóm Dự Án ChatFlow",
                    description = "Thảo luận kiến trúc và tiến độ Android & Backend",
                    ownerId = currentUserId,
                    members = listOf(
                        GroupMember(userId = currentUserId, username = "me", displayName = "Bạn", role = GroupRole.OWNER),
                        GroupMember(userId = "u2", username = "dev_android", displayName = "Android Lead", role = GroupRole.DEPUTY),
                        GroupMember(userId = "u3", username = "dev_backend", displayName = "Backend Lead", role = GroupRole.MEMBER),
                    ),
                    lastMessage = "Cập nhật dark UI và kết nối backend hoàn tất!",
                ),
                GroupChat(
                    id = "g_tech",
                    name = "Hội Anh Em Android",
                    description = "Chia sẻ kinh nghiệm Kotlin, Jetpack Compose và Material 3",
                    ownerId = "u_other",
                    members = listOf(
                        GroupMember(userId = "u_other", username = "lead_tech", displayName = "Tech Lead", role = GroupRole.OWNER),
                        GroupMember(userId = currentUserId, username = "me", displayName = "Bạn", role = GroupRole.DEPUTY),
                    ),
                    lastMessage = "Compose BOM 2026 mượt mà.",
                ),
            )
        )
    }

    var loading by remember { mutableStateOf(false) }
    var showCreateGroupDialog by remember { mutableStateOf(false) }
    var selectedGroupForDetail by remember { mutableStateOf<GroupChat?>(null) }
    var groupToLeave by remember { mutableStateOf<GroupChat?>(null) }
    var groupToDelete by remember { mutableStateOf<GroupChat?>(null) }
    var memberToRemove by remember { mutableStateOf<Pair<GroupChat, GroupMember>?>(null) }
    var noticeMessage by remember { mutableStateOf<String?>(null) }

    // Fetch groups from backend on launch
    LaunchedEffect(groupRepository) {
        if (groupRepository != null) {
            loading = true
            try {
                val remote = groupRepository.getGroups()
                if (remote.isNotEmpty()) {
                    groups = remote
                }
            } catch (_: Exception) {
                // Keep local groups if backend endpoint not active
            } finally {
                loading = false
            }
        }
    }

    if (selectedGroupForDetail != null && groupRepository != null) {
        GroupDetailScreen(
            groupId = selectedGroupForDetail!!.id,
            currentUserId = currentUserId,
            groupRepository = groupRepository,
            onBack = { selectedGroupForDetail = null },
            onLeaveGroupSuccess = {
                val leftId = selectedGroupForDetail?.id
                groups = groups.filter { it.id != leftId }
                selectedGroupForDetail = null
            },
            modifier = modifier
        )
        return
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = {
                    Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                        Text(
                            "Nhóm trò chuyện",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onBackground
                        )
                        Text(
                            "${groups.size} nhóm tham gia",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                },
                actions = {
                    IconButton(onClick = { showCreateGroupDialog = true }) {
                        Icon(
                            Icons.Outlined.GroupAdd,
                            contentDescription = "Tạo nhóm mới",
                            tint = MaterialTheme.colorScheme.primary
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surface),
            )
        },
        bottomBar = {
            ChatFlowBottomBar(
                selectedTab = 2,
                onSelectTab = { index ->
                    when (index) {
                        0 -> onOpenChats()
                        1 -> onOpenSocial()
                        2 -> {} // Already on Groups
                        3 -> onOpenProfile()
                    }
                }
            )
        },
        modifier = modifier
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentPadding = PaddingValues(horizontal = 18.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            noticeMessage?.let { notice ->
                item {
                    ChatFlowNotice(notice, isError = false)
                }
            }

            if (loading) {
                item {
                    Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
                    }
                }
            } else if (groups.isEmpty()) {
                item {
                    ChatFlowEmptyState(
                        title = "Chưa có nhóm nào",
                        description = "Tạo nhóm đầu tiên để cùng nhiều bạn bè trò chuyện!",
                        actionLabel = "Tạo nhóm mới",
                        onAction = { showCreateGroupDialog = true },
                        icon = Icons.Outlined.Group,
                    )
                }
            } else {
                items(groups, key = { it.id }) { group ->
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(ChatFlowTokens.radiusMedium))
                            .clickable { selectedGroupForDetail = group },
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
                            Surface(
                                shape = CircleShape,
                                color = MaterialTheme.colorScheme.secondaryContainer,
                                modifier = Modifier.size(50.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        Icons.Outlined.Group,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.secondary,
                                        modifier = Modifier.size(26.dp)
                                    )
                                }
                            }
                            Spacer(Modifier.width(14.dp))
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        group.name,
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        "${group.memberCount} thành viên",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.primary,
                                        fontSize = 11.sp
                                    )
                                }
                                Text(
                                    group.lastMessage.ifBlank { group.description },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    // Create Group Dialog
    if (showCreateGroupDialog) {
        var groupName by remember { mutableStateOf("") }
        var groupDesc by remember { mutableStateOf("") }
        var selectedMemberIds by remember { mutableStateOf(setOf<String>()) }
        var creating by remember { mutableStateOf(false) }

        AlertDialog(
            onDismissRequest = { if (!creating) showCreateGroupDialog = false },
            title = { Text("Tạo nhóm mới", fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = groupName,
                        onValueChange = { groupName = it },
                        label = { Text("Tên nhóm") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedContainerColor = MaterialTheme.colorScheme.surfaceVariant,
                            unfocusedContainerColor = MaterialTheme.colorScheme.surfaceVariant,
                        )
                    )
                    OutlinedTextField(
                        value = groupDesc,
                        onValueChange = { groupDesc = it },
                        label = { Text("Mô tả nhóm") },
                        maxLines = 2,
                        modifier = Modifier.fillMaxWidth(),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedContainerColor = MaterialTheme.colorScheme.surfaceVariant,
                            unfocusedContainerColor = MaterialTheme.colorScheme.surfaceVariant,
                        )
                    )
                    Text("Chọn thành viên từ bạn bè:", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                    if (friends.isEmpty()) {
                        Text("Chưa có bạn bè để thêm vào nhóm.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    } else {
                        LazyColumn(modifier = Modifier.height(140.dp)) {
                            items(friends, key = { it.id }) { friend ->
                                val selected = friend.id in selectedMemberIds
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable {
                                            selectedMemberIds = if (selected) selectedMemberIds - friend.id else selectedMemberIds + friend.id
                                        }
                                        .padding(vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    ChatFlowAvatar(label = friend.displayName ?: friend.username ?: "Bạn", size = 30.dp)
                                    Text(friend.displayName ?: friend.username ?: "Bạn", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                                    if (selected) {
                                        Icon(Icons.Outlined.Check, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                                    }
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        creating = true
                        coroutineScope.launch {
                            try {
                                val created = if (groupRepository != null) {
                                    groupRepository.createGroup(groupName.trim(), groupDesc.trim(), selectedMemberIds.toList())
                                } else {
                                    GroupChat(
                                        id = "g_${System.currentTimeMillis()}",
                                        name = groupName.trim(),
                                        description = groupDesc.trim(),
                                        ownerId = currentUserId,
                                        members = listOf(GroupMember(userId = currentUserId, username = "me", displayName = "Bạn", role = GroupRole.OWNER)),
                                        lastMessage = "Nhóm vừa được tạo."
                                    )
                                }
                                groups = groups + created
                                noticeMessage = "Đã tạo nhóm '${created.name}' thành công."
                            } catch (e: Exception) {
                                noticeMessage = "Không thể tạo nhóm trên backend: ${e.message}"
                            } finally {
                                creating = false
                                showCreateGroupDialog = false
                            }
                        }
                    },
                    enabled = groupName.isNotBlank() && !creating
                ) {
                    if (creating) {
                        CircularProgressIndicator(modifier = Modifier.size(16.dp), color = MaterialTheme.colorScheme.onPrimary, strokeWidth = 2.dp)
                    } else {
                        Text("Tạo")
                    }
                }
            },
            dismissButton = {
                TextButton(onClick = { showCreateGroupDialog = false }) { Text("Hủy") }
            },
            containerColor = MaterialTheme.colorScheme.surface,
        )
    }

    // Group Details and Member Management Modal
    selectedGroupForDetail?.let { group ->
        val isOwner = group.ownerId == currentUserId
        val myRole = group.members.firstOrNull { it.userId == currentUserId }?.role ?: if (isOwner) GroupRole.OWNER else GroupRole.MEMBER
        val canManageMembers = myRole == GroupRole.OWNER || myRole == GroupRole.DEPUTY

        AlertDialog(
            onDismissRequest = { selectedGroupForDetail = null },
            title = {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Surface(shape = CircleShape, color = MaterialTheme.colorScheme.secondaryContainer, modifier = Modifier.size(36.dp)) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(Icons.Outlined.Group, null, tint = MaterialTheme.colorScheme.secondary, modifier = Modifier.size(20.dp))
                        }
                    }
                    Text(group.name, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(group.description.ifBlank { "Không có mô tả." }, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    HorizontalDivider(Modifier.padding(vertical = 4.dp), color = MaterialTheme.colorScheme.outlineVariant)

                    Text("Danh sách thành viên (${group.members.size}):", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                    LazyColumn(modifier = Modifier.height(180.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(group.members, key = { it.userId }) { member ->
                            var showMemberMenu by remember { mutableStateOf(false) }

                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f), RoundedCornerShape(8.dp))
                                    .padding(horizontal = 8.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                ChatFlowAvatar(label = member.displayName.ifBlank { member.username }, size = 30.dp)
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(member.displayName.ifBlank { member.username }, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                                    Text("@${member.username}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }

                                Surface(
                                    color = when (member.role) {
                                        GroupRole.OWNER -> MaterialTheme.colorScheme.primaryContainer
                                        GroupRole.DEPUTY -> MaterialTheme.colorScheme.secondaryContainer
                                        GroupRole.MEMBER -> MaterialTheme.colorScheme.surfaceVariant
                                    },
                                    shape = RoundedCornerShape(4.dp)
                                ) {
                                    Text(
                                        member.role.displayLabel,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = when (member.role) {
                                            GroupRole.OWNER -> MaterialTheme.colorScheme.onPrimaryContainer
                                            GroupRole.DEPUTY -> MaterialTheme.colorScheme.onSecondaryContainer
                                            GroupRole.MEMBER -> MaterialTheme.colorScheme.onSurfaceVariant
                                        },
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                        fontSize = 10.sp
                                    )
                                }

                                // Actions for member
                                if (canManageMembers && member.userId != currentUserId) {
                                    Box {
                                        IconButton(onClick = { showMemberMenu = true }, modifier = Modifier.size(24.dp)) {
                                            Icon(Icons.Outlined.MoreVert, contentDescription = "Thao tác", modifier = Modifier.size(16.dp))
                                        }
                                        DropdownMenu(expanded = showMemberMenu, onDismissRequest = { showMemberMenu = false }) {
                                            if (myRole == GroupRole.OWNER) {
                                                if (member.role == GroupRole.MEMBER) {
                                                    DropdownMenuItem(
                                                        text = { Text("Bổ nhiệm phó nhóm (DEPUTY)") },
                                                        onClick = {
                                                            showMemberMenu = false
                                                            coroutineScope.launch {
                                                                groupRepository?.updateMemberRole(group.id, member.userId, GroupRole.DEPUTY)
                                                                val updatedMembers = group.members.map { if (it.userId == member.userId) it.copy(role = GroupRole.DEPUTY) else it }
                                                                selectedGroupForDetail = group.copy(members = updatedMembers)
                                                                noticeMessage = "Đã bổ nhiệm ${member.displayName} làm Phó nhóm."
                                                            }
                                                        }
                                                    )
                                                } else if (member.role == GroupRole.DEPUTY) {
                                                    DropdownMenuItem(
                                                        text = { Text("Hạ quyền xuống thành viên") },
                                                        onClick = {
                                                            showMemberMenu = false
                                                            coroutineScope.launch {
                                                                groupRepository?.updateMemberRole(group.id, member.userId, GroupRole.MEMBER)
                                                                val updatedMembers = group.members.map { if (it.userId == member.userId) it.copy(role = GroupRole.MEMBER) else it }
                                                                selectedGroupForDetail = group.copy(members = updatedMembers)
                                                                noticeMessage = "Đã chuyển ${member.displayName} về thành viên."
                                                            }
                                                        }
                                                    )
                                                }
                                                DropdownMenuItem(
                                                    text = { Text("Chuyển quyền trưởng nhóm (OWNER)") },
                                                    onClick = {
                                                        showMemberMenu = false
                                                        coroutineScope.launch {
                                                            groupRepository?.transferOwnership(group.id, member.userId)
                                                            selectedGroupForDetail = group.copy(ownerId = member.userId)
                                                            noticeMessage = "Đã chuyển quyền trưởng nhóm cho ${member.displayName}."
                                                        }
                                                    }
                                                )
                                            }
                                            DropdownMenuItem(
                                                text = { Text("Xóa khỏi nhóm", color = MaterialTheme.colorScheme.error) },
                                                onClick = {
                                                    showMemberMenu = false
                                                    memberToRemove = group to member
                                                }
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    HorizontalDivider(Modifier.padding(vertical = 4.dp), color = MaterialTheme.colorScheme.outlineVariant)

                    // Danger actions: Leave or Delete Group
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        TextButton(
                            onClick = { groupToLeave = group },
                            colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.AutoMirrored.Outlined.ExitToApp, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Rời nhóm", fontSize = 12.sp)
                        }
                        if (isOwner) {
                            TextButton(
                                onClick = { groupToDelete = group },
                                colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Outlined.DeleteOutline, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Xóa nhóm", fontSize = 12.sp)
                            }
                        }
                    }
                }
            },
            confirmButton = {
                Button(onClick = {
                    val id = group.id
                    selectedGroupForDetail = null
                    onOpenGroupChat(id)
                }) {
                    Text("Vào nhóm chat")
                }
            },
            dismissButton = {
                TextButton(onClick = { selectedGroupForDetail = null }) { Text("Đóng") }
            },
            containerColor = MaterialTheme.colorScheme.surface,
        )
    }

    // Leave Group Confirmation Dialog
    groupToLeave?.let { group ->
        AlertDialog(
            onDismissRequest = { groupToLeave = null },
            title = { Text("Rời nhóm?", fontWeight = FontWeight.Bold) },
            text = { Text("Bạn có chắc chắn muốn rời khỏi nhóm '${group.name}' không?") },
            confirmButton = {
                Button(
                    onClick = {
                        coroutineScope.launch {
                            groupRepository?.leaveGroup(group.id)
                            groups = groups.filter { it.id != group.id }
                            selectedGroupForDetail = null
                            groupToLeave = null
                            noticeMessage = "Đã rời nhóm '${group.name}'."
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                ) {
                    Text("Rời nhóm")
                }
            },
            dismissButton = {
                TextButton(onClick = { groupToLeave = null }) { Text("Hủy") }
            },
            containerColor = MaterialTheme.colorScheme.surface,
        )
    }

    // Delete Group Confirmation Dialog
    groupToDelete?.let { group ->
        AlertDialog(
            onDismissRequest = { groupToDelete = null },
            title = { Text("Xóa nhóm trò chuyện?", fontWeight = FontWeight.Bold) },
            text = { Text("Hành động này sẽ giải tán nhóm '${group.name}' và xóa toàn bộ dữ liệu đối với tất cả thành viên.") },
            confirmButton = {
                Button(
                    onClick = {
                        coroutineScope.launch {
                            groupRepository?.deleteGroup(group.id)
                            groups = groups.filter { it.id != group.id }
                            selectedGroupForDetail = null
                            groupToDelete = null
                            noticeMessage = "Đã xóa nhóm '${group.name}'."
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                ) {
                    Text("Xóa nhóm")
                }
            },
            dismissButton = {
                TextButton(onClick = { groupToDelete = null }) { Text("Hủy") }
            },
            containerColor = MaterialTheme.colorScheme.surface,
        )
    }

    // Remove Member Confirmation Dialog
    memberToRemove?.let { (group, member) ->
        AlertDialog(
            onDismissRequest = { memberToRemove = null },
            title = { Text("Xóa thành viên?", fontWeight = FontWeight.Bold) },
            text = { Text("Bạn có chắc muốn xóa '${member.displayName}' khỏi nhóm không?") },
            confirmButton = {
                Button(
                    onClick = {
                        coroutineScope.launch {
                            groupRepository?.removeMember(group.id, member.userId)
                            val updatedMembers = group.members.filter { it.userId != member.userId }
                            val updatedGroup = group.copy(members = updatedMembers)
                            groups = groups.map { if (it.id == group.id) updatedGroup else it }
                            selectedGroupForDetail = updatedGroup
                            memberToRemove = null
                            noticeMessage = "Đã xóa ${member.displayName} khỏi nhóm."
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                ) {
                    Text("Xóa")
                }
            },
            dismissButton = {
                TextButton(onClick = { memberToRemove = null }) { Text("Hủy") }
            },
            containerColor = MaterialTheme.colorScheme.surface,
        )
    }
}
