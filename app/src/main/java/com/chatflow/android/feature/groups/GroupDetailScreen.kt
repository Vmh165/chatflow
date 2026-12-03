package com.chatflow.android.feature.groups

import android.graphics.BitmapFactory
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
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
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.ExitToApp
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Group
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.PersonAdd
import androidx.compose.material.icons.outlined.PhotoCamera
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.Star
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
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.chatflow.android.data.backend.BackendFriend
import com.chatflow.android.data.backend.BackendGroupRepository
import com.chatflow.android.data.backend.BackendSocialRepository
import com.chatflow.android.domain.chat.ChatMessage
import com.chatflow.android.domain.group.GroupChat
import com.chatflow.android.domain.group.GroupMember
import com.chatflow.android.domain.group.GroupRole
import com.chatflow.android.feature.chat.ChatSharedFilesTab
import com.chatflow.android.feature.chat.ChatSharedMediaTab
import com.chatflow.android.feature.chat.isDocItem
import com.chatflow.android.feature.chat.isMediaItem
import com.chatflow.android.ui.components.ChatFlowAvatarWithUrl
import com.chatflow.android.ui.components.ChatFlowEmptyState
import com.chatflow.android.ui.components.ChatFlowNotice
import com.chatflow.android.ui.components.FullscreenImageDialog
import com.chatflow.android.ui.components.UserPresenceStatus
import com.chatflow.android.ui.theme.ChatFlowTokens
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GroupDetailScreen(
    groupId: String,
    currentUserId: String,
    groupRepository: BackendGroupRepository,
    socialRepository: BackendSocialRepository? = null,
    messages: List<ChatMessage> = emptyList(),
    onBack: () -> Unit,
    onLeaveGroupSuccess: () -> Unit = onBack,
    modifier: Modifier = Modifier,
    viewModel: GroupDetailViewModel = remember(groupId) {
        GroupDetailViewModel(groupRepository, socialRepository)
    },
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    // Tab state: 0 = Info+Members, 1 = Ảnh & Video, 2 = Tài liệu
    var selectedTab by remember { mutableStateOf(0) }
    var fullscreenImageUrl by remember { mutableStateOf<String?>(null) }

    val mediaMessages = remember(messages) { messages.filter { it.isMediaItem() } }
    val docMessages = remember(messages) { messages.filter { it.isDocItem() } }

    if (fullscreenImageUrl != null) {
        FullscreenImageDialog(url = fullscreenImageUrl!!, onDismiss = { fullscreenImageUrl = null })
    }

    var showEditDialog by remember { mutableStateOf(false) }
    var showAddMemberDialog by remember { mutableStateOf(false) }
    var memberToRemove by remember { mutableStateOf<GroupMember?>(null) }
    var memberToTransfer by remember { mutableStateOf<GroupMember?>(null) }
    var showLeaveConfirmDialog by remember { mutableStateOf(false) }
    var showOwnerLeaveBlockedDialog by remember { mutableStateOf(false) }
    var showSoleMemberLeaveDialog by remember { mutableStateOf(false) }
    var showDeleteConfirmDialog by remember { mutableStateOf(false) }

    val context = LocalContext.current
    var selectedAvatarBytes by remember { mutableStateOf<ByteArray?>(null) }
    var selectedAvatarName by remember { mutableStateOf<String?>(null) }
    var selectedAvatarMime by remember { mutableStateOf<String?>(null) }

    val groupImagePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri: Uri? ->
        if (uri != null) {
            val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
            if (bytes != null && bytes.isNotEmpty()) {
                selectedAvatarBytes = bytes
                selectedAvatarName = uri.lastPathSegment?.substringAfterLast('/') ?: "group_avatar.jpg"
                selectedAvatarMime = context.contentResolver.getType(uri) ?: "image/jpeg"
            }
        }
    }

    var memberSearchFilter by remember { mutableStateOf("") }

    LaunchedEffect(groupId) {
        viewModel.loadGroup(groupId)
        viewModel.loadFriends()
    }

    val group = state.group
    val isOwner = state.isOwner(currentUserId)
    val canManage = state.canManageMembers(currentUserId)
    val canEdit = state.canEditGroup(currentUserId)

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        "Thông tin nhóm",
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
                actions = {
                    if (canEdit && group != null) {
                        IconButton(onClick = { showEditDialog = true }) {
                            Icon(
                                Icons.Outlined.Edit,
                                contentDescription = "Chỉnh sửa nhóm",
                                tint = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                    IconButton(onClick = { viewModel.refreshGroup() }) {
                        Icon(
                            Icons.Outlined.Refresh,
                            contentDescription = "Làm mới",
                            tint = MaterialTheme.colorScheme.onBackground
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surface),
            )
        },
        modifier = modifier
    ) { padding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
        ) {
            when {
                state.isLoading && group == null -> {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
                    }
                }
                state.error != null && group == null -> {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        ChatFlowEmptyState(
                            title = "Không thể tải nhóm",
                            description = state.error ?: "Đã xảy ra lỗi khi nạp thông tin nhóm.",
                            actionLabel = "Thử lại",
                            onAction = { viewModel.loadGroup(groupId) },
                            icon = Icons.Outlined.Info
                        )
                    }
                }
                group != null -> {
                    val filteredMembers = remember(group.members, memberSearchFilter) {
                        if (memberSearchFilter.isBlank()) group.members else {
                            val q = memberSearchFilter.trim()
                            group.members.filter {
                                it.displayName.contains(q, ignoreCase = true) ||
                                        it.username.contains(q, ignoreCase = true)
                            }
                        }
                    }

                    // ── Tab row (Info/Members | Ảnh & Video | Tài liệu) ──────
                    Column(modifier = Modifier.fillMaxSize()) {
                        TabRow(
                            selectedTabIndex = selectedTab,
                            containerColor = MaterialTheme.colorScheme.surface,
                            contentColor = MaterialTheme.colorScheme.primary,
                        ) {
                            listOf("Thông tin", "Ảnh & Video", "Tài liệu").forEachIndexed { idx, label ->
                                Tab(
                                    selected = selectedTab == idx,
                                    onClick = { selectedTab = idx },
                                    text = {
                                        Text(
                                            label,
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = if (selectedTab == idx) FontWeight.Bold else FontWeight.Normal
                                        )
                                    }
                                )
                            }
                        }
                        HorizontalDivider()

                        when (selectedTab) {
                            1 -> ChatSharedMediaTab(
                                mediaMessages = mediaMessages,
                                isLoading = false,
                                canLoadMore = false,
                                onLoadMore = {},
                                onImageClick = { url -> fullscreenImageUrl = url },
                                modifier = Modifier.fillMaxSize(),
                            )
                            2 -> ChatSharedFilesTab(
                                fileMessages = docMessages,
                                isLoading = false,
                                canLoadMore = false,
                                onLoadMore = {},
                                onFileClick = {},
                                modifier = Modifier.fillMaxSize(),
                            )
                            else -> LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        // Notice banner
                        state.error?.let { err ->
                            item { ChatFlowNotice(err, isError = true) }
                        }
                        state.successNotice?.let { msg ->
                            item { ChatFlowNotice(msg, isError = false) }
                        }

                        // Group Info Card
                        item {
                            Card(
                                modifier = Modifier.fillMaxWidth(),
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                                shape = RoundedCornerShape(ChatFlowTokens.radiusMedium),
                                border = androidx.compose.foundation.BorderStroke(
                                    1.dp,
                                    MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
                                ),
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(18.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    // Avatar
                                    ChatFlowAvatarWithUrl(
                                        avatarUrl = group.avatarUrl,
                                        label = group.name,
                                        size = 80.dp
                                    )

                                    // Name
                                    Text(
                                        text = group.name,
                                        style = MaterialTheme.typography.titleLarge,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        textAlign = TextAlign.Center
                                    )

                                    // Description
                                    Text(
                                        text = if (group.description.isNotBlank()) group.description else "Chưa có mô tả nhóm.",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        textAlign = TextAlign.Center
                                    )

                                    HorizontalDivider(
                                        modifier = Modifier.padding(vertical = 4.dp),
                                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
                                    )

                                    // Metadata Row
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceEvenly,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                            Text(
                                                "${group.memberCount}",
                                                style = MaterialTheme.typography.titleMedium,
                                                fontWeight = FontWeight.Bold,
                                                color = MaterialTheme.colorScheme.primary
                                            )
                                            Text(
                                                "Thành viên",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }

                                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                            Text(
                                                group.getEffectiveOwnerName(),
                                                style = MaterialTheme.typography.titleSmall,
                                                fontWeight = FontWeight.SemiBold,
                                                color = MaterialTheme.colorScheme.onSurface,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Text(
                                                "Người tạo",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }

                                        val createdDateStr = remember(group.createdAtEpochMillis) {
                                            group.createdAtEpochMillis?.let {
                                                SimpleDateFormat("dd/MM/yyyy", Locale.getDefault()).format(Date(it))
                                            } ?: "Gần đây"
                                        }
                                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                            Text(
                                                createdDateStr,
                                                style = MaterialTheme.typography.titleSmall,
                                                fontWeight = FontWeight.SemiBold,
                                                color = MaterialTheme.colorScheme.onSurface
                                            )
                                            Text(
                                                "Ngày tạo",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }

                                    // Action buttons row (Edit & Add Member)
                                    if (canManage) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(top = 6.dp),
                                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                                        ) {
                                            Button(
                                                onClick = { showAddMemberDialog = true },
                                                modifier = Modifier.weight(1f),
                                                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
                                                shape = RoundedCornerShape(ChatFlowTokens.radiusMedium)
                                            ) {
                                                Icon(Icons.Outlined.PersonAdd, contentDescription = null, modifier = Modifier.size(16.dp))
                                                Spacer(Modifier.width(6.dp))
                                                Text("Thêm người", fontSize = 13.sp)
                                            }

                                            if (canEdit) {
                                                OutlinedButton(
                                                    onClick = { showEditDialog = true },
                                                    modifier = Modifier.weight(1f),
                                                    shape = RoundedCornerShape(ChatFlowTokens.radiusMedium)
                                                ) {
                                                    Icon(Icons.Outlined.Edit, contentDescription = null, modifier = Modifier.size(16.dp))
                                                    Spacer(Modifier.width(6.dp))
                                                    Text("Chỉnh sửa", fontSize = 13.sp)
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        // Members Header
                        item {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(top = 8.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    "Thành viên (${group.members.size})",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onBackground
                                )

                                val myRole = state.currentUserRole(currentUserId)
                                Surface(
                                    color = when (myRole) {
                                        GroupRole.OWNER -> MaterialTheme.colorScheme.primaryContainer
                                        GroupRole.DEPUTY -> MaterialTheme.colorScheme.secondaryContainer
                                        GroupRole.MEMBER -> MaterialTheme.colorScheme.surfaceVariant
                                    },
                                    shape = RoundedCornerShape(6.dp)
                                ) {
                                    Text(
                                        "Vai trò của bạn: ${myRole.displayLabel}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = when (myRole) {
                                            GroupRole.OWNER -> MaterialTheme.colorScheme.onPrimaryContainer
                                            GroupRole.DEPUTY -> MaterialTheme.colorScheme.onSecondaryContainer
                                            GroupRole.MEMBER -> MaterialTheme.colorScheme.onSurfaceVariant
                                        },
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Medium
                                    )
                                }
                            }
                        }

                        // Search Members Field (if > 4 members)
                        if (group.members.size > 4) {
                            item {
                                OutlinedTextField(
                                    value = memberSearchFilter,
                                    onValueChange = { memberSearchFilter = it },
                                    placeholder = { Text("Tìm trong danh sách thành viên...") },
                                    singleLine = true,
                                    leadingIcon = {
                                        Icon(Icons.Outlined.Search, contentDescription = null, modifier = Modifier.size(18.dp))
                                    },
                                    modifier = Modifier.fillMaxWidth(),
                                    shape = RoundedCornerShape(ChatFlowTokens.radiusMedium),
                                    colors = OutlinedTextFieldDefaults.colors(
                                        focusedContainerColor = MaterialTheme.colorScheme.surface,
                                        unfocusedContainerColor = MaterialTheme.colorScheme.surface,
                                    )
                                )
                            }
                        }

                        // Member Items
                        if (filteredMembers.isEmpty()) {
                            item {
                                Text(
                                    "Không tìm thấy thành viên phù hợp.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(vertical = 12.dp)
                                )
                            }
                        } else {
                            items(filteredMembers, key = { it.userId }) { member ->
                                MemberRowItem(
                                    member = member,
                                    isCurrentUser = member.userId == currentUserId,
                                    currentUserRole = state.currentUserRole(currentUserId),
                                    onPromoteToDeputy = {
                                        viewModel.updateMemberRole(member.userId, GroupRole.DEPUTY)
                                    },
                                    onDemoteToMember = {
                                        viewModel.updateMemberRole(member.userId, GroupRole.MEMBER)
                                    },
                                    onTransferOwnership = {
                                        memberToTransfer = member
                                    },
                                    onRemoveMember = {
                                        memberToRemove = member
                                    }
                                )
                            }
                        }

                        // Danger Zone Section
                        item {
                            Spacer(Modifier.height(16.dp))
                            Card(
                                modifier = Modifier.fillMaxWidth(),
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                                shape = RoundedCornerShape(ChatFlowTokens.radiusMedium),
                                border = androidx.compose.foundation.BorderStroke(
                                    1.dp,
                                    MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
                                ),
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(14.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Text(
                                        "Tùy chọn khác",
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )

                                    // Leave group
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(8.dp))
                                            .clickable {
                                                if (group.members.size <= 1) {
                                                    showSoleMemberLeaveDialog = true
                                                } else if (isOwner) {
                                                    showOwnerLeaveBlockedDialog = true
                                                } else {
                                                    showLeaveConfirmDialog = true
                                                }
                                            }
                                            .padding(vertical = 8.dp, horizontal = 4.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        Icon(
                                            Icons.AutoMirrored.Outlined.ExitToApp,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.error,
                                            modifier = Modifier.size(20.dp)
                                        )
                                        Text(
                                            "Rời khỏi nhóm",
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontWeight = FontWeight.Medium,
                                            color = MaterialTheme.colorScheme.error
                                        )
                                    }

                                    // Delete group (Owner only)
                                    if (isOwner) {
                                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clip(RoundedCornerShape(8.dp))
                                                .clickable { showDeleteConfirmDialog = true }
                                                .padding(vertical = 8.dp, horizontal = 4.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                                        ) {
                                            Icon(
                                                Icons.Outlined.DeleteOutline,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.error,
                                                modifier = Modifier.size(20.dp)
                                            )
                                            Column {
                                                Text(
                                                    "Giải tán nhóm trò chuyện",
                                                    style = MaterialTheme.typography.bodyMedium,
                                                    fontWeight = FontWeight.Medium,
                                                    color = MaterialTheme.colorScheme.error
                                                )
                                                Text(
                                                    "Xóa vĩnh viễn nhóm và toàn bộ tin nhắn đối với tất cả thành viên",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    fontSize = 11.sp
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    } // end LazyColumn (else tab)
                } // end when (selectedTab)
                } // end Column (tab wrapper)
                } // end group != null ->
            }
        }
    }

    // ==========================================
    // DIALOGS
    // ==========================================

    // Edit Group Dialog
    if (showEditDialog && group != null) {
        var editName by remember { mutableStateOf(group.name) }
        var editDesc by remember { mutableStateOf(group.description) }

        val previewBitmap = remember(selectedAvatarBytes) {
            selectedAvatarBytes?.let { BitmapFactory.decodeByteArray(it, 0, it.size) }
        }

        AlertDialog(
            onDismissRequest = {
                if (!state.isActionRunning) {
                    selectedAvatarBytes = null
                    showEditDialog = false
                }
            },
            title = { Text("Chỉnh sửa thông tin nhóm", fontWeight = FontWeight.Bold) },
            text = {
                Column(
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    // Avatar Preview & Picker
                    Box(
                        modifier = Modifier
                            .size(72.dp)
                            .clip(CircleShape)
                            .border(1.5.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.5f), CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        if (previewBitmap != null) {
                            Image(
                                bitmap = previewBitmap.asImageBitmap(),
                                contentDescription = "Xem trước ảnh nhóm",
                                modifier = Modifier.fillMaxSize()
                            )
                        } else {
                            ChatFlowAvatarWithUrl(
                                avatarUrl = group.avatarUrl,
                                label = editName.ifBlank { "N" },
                                size = 72.dp
                            )
                        }
                    }

                    OutlinedButton(
                        onClick = { groupImagePickerLauncher.launch("image/*") },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Outlined.PhotoCamera, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(if (selectedAvatarBytes != null) "Đổi ảnh khác" else "Chọn ảnh từ thiết bị")
                    }

                    OutlinedTextField(
                        value = editName,
                        onValueChange = { editName = it },
                        label = { Text("Tên nhóm *") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedContainerColor = MaterialTheme.colorScheme.surfaceVariant,
                            unfocusedContainerColor = MaterialTheme.colorScheme.surfaceVariant,
                        )
                    )

                    OutlinedTextField(
                        value = editDesc,
                        onValueChange = { editDesc = it },
                        label = { Text("Mô tả nhóm") },
                        maxLines = 3,
                        modifier = Modifier.fillMaxWidth(),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedContainerColor = MaterialTheme.colorScheme.surfaceVariant,
                            unfocusedContainerColor = MaterialTheme.colorScheme.surfaceVariant,
                        )
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.updateGroupInfoWithAvatar(
                            name = editName,
                            description = editDesc,
                            avatarBytes = selectedAvatarBytes,
                            fileName = selectedAvatarName,
                            mediaType = selectedAvatarMime,
                        )
                        selectedAvatarBytes = null
                        showEditDialog = false
                    },
                    enabled = editName.isNotBlank() && !state.isActionRunning
                ) {
                    if (state.isActionRunning) {
                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                    } else {
                        Text("Lưu thay đổi")
                    }
                }
            },
            dismissButton = {
                TextButton(onClick = {
                    selectedAvatarBytes = null
                    showEditDialog = false
                }) { Text("Hủy") }
            },
            containerColor = MaterialTheme.colorScheme.surface,
        )
    }

    // Add Member Dialog
    if (showAddMemberDialog && group != null) {
        var selectedTab by remember { mutableStateOf(0) }
        var searchQuery by remember { mutableStateOf("") }
        val existingMemberIds = remember(group.members) { group.members.map { it.userId }.toSet() }
        val candidateFriends = remember(state.friends, existingMemberIds) {
            state.friends.filter { it.id !in existingMemberIds }
        }

        AlertDialog(
            onDismissRequest = {
                viewModel.clearSearchResults()
                showAddMemberDialog = false
            },
            title = { Text("Thêm thành viên mới", fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    TabRow(selectedTabIndex = selectedTab) {
                        Tab(
                            selected = selectedTab == 0,
                            onClick = { selectedTab = 0 },
                            text = { Text("Bạn bè (${candidateFriends.size})", fontSize = 12.sp) }
                        )
                        Tab(
                            selected = selectedTab == 1,
                            onClick = { selectedTab = 1 },
                            text = { Text("Tìm kiếm", fontSize = 12.sp) }
                        )
                    }

                    if (selectedTab == 0) {
                        // Friends Tab
                        if (candidateFriends.isEmpty()) {
                            Text(
                                "Tất cả bạn bè đã tham gia nhóm hoặc bạn chưa có bạn bè mới.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(vertical = 12.dp)
                            )
                        } else {
                            LazyColumn(modifier = Modifier.height(220.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                items(candidateFriends, key = { it.id }) { friend ->
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f), RoundedCornerShape(8.dp))
                                            .padding(8.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        ChatFlowAvatarWithUrl(
                                            avatarUrl = friend.avatarUrl,
                                            label = friend.displayName ?: friend.username ?: "Bạn",
                                            size = 36.dp
                                        )
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                friend.displayName ?: friend.username ?: "Bạn bè",
                                                style = MaterialTheme.typography.bodyMedium,
                                                fontWeight = FontWeight.SemiBold
                                            )
                                            if (friend.username != null) {
                                                Text(
                                                    "@${friend.username}",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                        }
                                        Button(
                                            onClick = { viewModel.addMember(friend.id) },
                                            modifier = Modifier.height(32.dp),
                                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp)
                                        ) {
                                            Text("Thêm", fontSize = 12.sp)
                                        }
                                    }
                                }
                            }
                        }
                    } else {
                        // Search Tab
                        OutlinedTextField(
                            value = searchQuery,
                            onValueChange = {
                                searchQuery = it
                                viewModel.searchUsers(it)
                            },
                            placeholder = { Text("Nhập username hoặc tên...") },
                            singleLine = true,
                            leadingIcon = {
                                Icon(Icons.Outlined.Search, contentDescription = null, modifier = Modifier.size(18.dp))
                            },
                            modifier = Modifier.fillMaxWidth(),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedContainerColor = MaterialTheme.colorScheme.surfaceVariant,
                                unfocusedContainerColor = MaterialTheme.colorScheme.surfaceVariant,
                            )
                        )

                        if (state.isSearchingUsers) {
                            Box(Modifier.fillMaxWidth().height(100.dp), contentAlignment = Alignment.Center) {
                                CircularProgressIndicator(color = MaterialTheme.colorScheme.primary, modifier = Modifier.size(24.dp))
                            }
                        } else if (state.searchResults.isEmpty() && searchQuery.isNotBlank()) {
                            Text(
                                "Không tìm thấy người dùng phù hợp.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(vertical = 12.dp)
                            )
                        } else {
                            LazyColumn(modifier = Modifier.height(200.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                items(state.searchResults, key = { it.id }) { user ->
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f), RoundedCornerShape(8.dp))
                                            .padding(8.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        ChatFlowAvatarWithUrl(
                                            avatarUrl = user.avatarUrl,
                                            label = user.displayName ?: user.username ?: "Người dùng",
                                            size = 36.dp
                                        )
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                user.displayName ?: user.username ?: "Người dùng",
                                                style = MaterialTheme.typography.bodyMedium,
                                                fontWeight = FontWeight.SemiBold
                                            )
                                            if (!user.username.isNullOrBlank()) {
                                                Text(
                                                    "@${user.username}",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                        }
                                        Button(
                                            onClick = { viewModel.addMember(user.id) },
                                            modifier = Modifier.height(32.dp),
                                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp)
                                        ) {
                                            Text("Thêm", fontSize = 12.sp)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {},
            dismissButton = {
                TextButton(onClick = {
                    viewModel.clearSearchResults()
                    showAddMemberDialog = false
                }) {
                    Text("Đóng")
                }
            },
            containerColor = MaterialTheme.colorScheme.surface,
        )
    }

    // Remove Member Confirmation Dialog
    memberToRemove?.let { member ->
        AlertDialog(
            onDismissRequest = { memberToRemove = null },
            title = { Text("Xóa thành viên?", fontWeight = FontWeight.Bold) },
            text = { Text("Bạn có chắc chắn muốn xóa '${member.displayName}' khỏi nhóm không?") },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.removeMember(member.userId)
                        memberToRemove = null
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

    // Transfer Ownership Confirmation Dialog
    memberToTransfer?.let { member ->
        AlertDialog(
            onDismissRequest = { memberToTransfer = null },
            title = { Text("Chuyển quyền Trưởng nhóm?", fontWeight = FontWeight.Bold) },
            text = {
                Text("Sau khi chuyển quyền cho '${member.displayName}', bạn sẽ trở thành thành viên thường của nhóm và không còn toàn quyền quản trị.")
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.transferOwnership(member.userId)
                        memberToTransfer = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary)
                ) {
                    Text("Chuyển quyền")
                }
            },
            dismissButton = {
                TextButton(onClick = { memberToTransfer = null }) { Text("Hủy") }
            },
            containerColor = MaterialTheme.colorScheme.surface,
        )
    }

    // Owner Leave Blocked Dialog
    if (showOwnerLeaveBlockedDialog) {
        AlertDialog(
            onDismissRequest = { showOwnerLeaveBlockedDialog = false },
            title = { Text("Không thể rời nhóm", fontWeight = FontWeight.Bold) },
            text = {
                Text("Bạn hiện là Trưởng nhóm. Trước khi rời khỏi nhóm, bạn phải chuyển quyền Trưởng nhóm cho một thành viên khác, hoặc thực hiện Giải tán nhóm.")
            },
            confirmButton = {
                Button(onClick = { showOwnerLeaveBlockedDialog = false }) {
                    Text("Đã hiểu")
                }
            },
            containerColor = MaterialTheme.colorScheme.surface,
        )
    }

    // Sole Member Leave Dialog (Disbands the group)
    if (showSoleMemberLeaveDialog && group != null) {
        AlertDialog(
            onDismissRequest = { showSoleMemberLeaveDialog = false },
            title = { Text("Rời nhóm & Giải tán?", fontWeight = FontWeight.Bold) },
            text = {
                Text("Bạn là thành viên duy nhất còn lại trong nhóm '${group.name}'. Rời khỏi nhóm đồng nghĩa với việc giải tán nhóm vĩnh viễn trên hệ thống. Bạn có chắc chắn không?")
            },
            confirmButton = {
                Button(
                    onClick = {
                        showSoleMemberLeaveDialog = false
                        viewModel.deleteGroup {
                            onLeaveGroupSuccess()
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                ) {
                    Text("Giải tán & Rời nhóm")
                }
            },
            dismissButton = {
                TextButton(onClick = { showSoleMemberLeaveDialog = false }) { Text("Hủy") }
            },
            containerColor = MaterialTheme.colorScheme.surface,
        )
    }

    // Leave Group Confirmation Dialog
    if (showLeaveConfirmDialog && group != null) {
        AlertDialog(
            onDismissRequest = { showLeaveConfirmDialog = false },
            title = { Text("Rời nhóm?", fontWeight = FontWeight.Bold) },
            text = { Text("Bạn có chắc chắn muốn rời khỏi nhóm '${group.name}' không?") },
            confirmButton = {
                Button(
                    onClick = {
                        showLeaveConfirmDialog = false
                        viewModel.leaveGroup {
                            onLeaveGroupSuccess()
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                ) {
                    Text("Rời nhóm")
                }
            },
            dismissButton = {
                TextButton(onClick = { showLeaveConfirmDialog = false }) { Text("Hủy") }
            },
            containerColor = MaterialTheme.colorScheme.surface,
        )
    }

    // Delete Group Confirmation Dialog
    if (showDeleteConfirmDialog && group != null) {
        AlertDialog(
            onDismissRequest = { showDeleteConfirmDialog = false },
            title = { Text("Giải tán nhóm?", fontWeight = FontWeight.Bold) },
            text = {
                Text(
                    "Hành động này sẽ giải tán nhóm '${group.name}' vĩnh viễn. Toàn bộ tin nhắn và dữ liệu nhóm sẽ bị xóa đối với tất cả thành viên."
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showDeleteConfirmDialog = false
                        viewModel.deleteGroup {
                            onLeaveGroupSuccess()
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                ) {
                    Text("Giải tán")
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteConfirmDialog = false }) { Text("Hủy") }
            },
            containerColor = MaterialTheme.colorScheme.surface,
        )
    }
}

@Composable
private fun MemberRowItem(
    member: GroupMember,
    isCurrentUser: Boolean,
    currentUserRole: GroupRole,
    onPromoteToDeputy: () -> Unit,
    onDemoteToMember: () -> Unit,
    onTransferOwnership: () -> Unit,
    onRemoveMember: () -> Unit,
) {
    var showMenu by remember { mutableStateOf(false) }

    // Can current user manage this specific member?
    val canManageThisMember = when (currentUserRole) {
        GroupRole.OWNER -> !isCurrentUser // Owner can manage anyone except themselves
        GroupRole.DEPUTY -> !isCurrentUser && member.role == GroupRole.MEMBER // Deputy can only manage regular members
        GroupRole.MEMBER -> false
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surface, RoundedCornerShape(ChatFlowTokens.radiusMedium))
            .border(
                1.dp,
                MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f),
                RoundedCornerShape(ChatFlowTokens.radiusMedium)
            )
            .padding(10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // Avatar with online status
        ChatFlowAvatarWithUrl(
            avatarUrl = member.avatarUrl,
            label = member.displayName.ifBlank { member.username },
            size = 40.dp,
            status = if (member.isOnline) UserPresenceStatus.ONLINE else null
        )

        // Member Info
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = member.displayName.ifBlank { member.username },
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (isCurrentUser) {
                    Text(
                        "(Bạn)",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                        fontSize = 11.sp
                    )
                }
            }
            Text(
                "@${member.username}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        // Role badge
        Surface(
            color = when (member.role) {
                GroupRole.OWNER -> MaterialTheme.colorScheme.primaryContainer
                GroupRole.DEPUTY -> MaterialTheme.colorScheme.secondaryContainer
                GroupRole.MEMBER -> MaterialTheme.colorScheme.surfaceVariant
            },
            shape = RoundedCornerShape(4.dp)
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                if (member.role == GroupRole.OWNER) {
                    Icon(
                        Icons.Outlined.Star,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.size(10.dp)
                    )
                } else if (member.role == GroupRole.DEPUTY) {
                    Icon(
                        Icons.Outlined.Shield,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.size(10.dp)
                    )
                }
                Text(
                    member.role.displayLabel,
                    style = MaterialTheme.typography.labelSmall,
                    color = when (member.role) {
                        GroupRole.OWNER -> MaterialTheme.colorScheme.onPrimaryContainer
                        GroupRole.DEPUTY -> MaterialTheme.colorScheme.onSecondaryContainer
                        GroupRole.MEMBER -> MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Medium
                )
            }
        }

        // Action menu
        if (canManageThisMember) {
            Box {
                IconButton(
                    onClick = { showMenu = true },
                    modifier = Modifier.size(44.dp)
                ) {
                    Icon(
                        Icons.Outlined.MoreVert,
                        contentDescription = "Thao tác",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp)
                    )
                }

                DropdownMenu(expanded = showMenu, onDismissRequest = { showMenu = false }) {
                    if (currentUserRole == GroupRole.OWNER) {
                        if (member.role == GroupRole.MEMBER) {
                            DropdownMenuItem(
                                text = { Text("Bổ nhiệm Phó nhóm") },
                                onClick = {
                                    showMenu = false
                                    onPromoteToDeputy()
                                }
                            )
                        } else if (member.role == GroupRole.DEPUTY) {
                            DropdownMenuItem(
                                text = { Text("Hạ quyền xuống Thành viên") },
                                onClick = {
                                    showMenu = false
                                    onDemoteToMember()
                                }
                            )
                        }
                        DropdownMenuItem(
                            text = { Text("Chuyển quyền Trưởng nhóm") },
                            onClick = {
                                showMenu = false
                                onTransferOwnership()
                            }
                        )
                    }
                    DropdownMenuItem(
                        text = { Text("Xóa khỏi nhóm", color = MaterialTheme.colorScheme.error) },
                        onClick = {
                            showMenu = false
                            onRemoveMember()
                        }
                    )
                }
            }
        }
    }
}


