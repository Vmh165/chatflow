package com.chatflow.android.feature.profile

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Logout
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.DarkMode
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.Phone
import androidx.compose.material.icons.outlined.PhotoCamera
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Save
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.chatflow.android.data.backend.BackendAvatarFile
import com.chatflow.android.data.backend.BackendUserProfile
import com.chatflow.android.domain.auth.ChatUser
import com.chatflow.android.ui.components.ChatFlowAvatar
import com.chatflow.android.ui.components.ChatFlowBottomBar
import com.chatflow.android.ui.components.ChatFlowNotice
import com.chatflow.android.ui.components.ChatFlowSectionHeading
import com.chatflow.android.ui.components.UserPresenceStatus
import com.chatflow.android.ui.theme.ChatFlowTokens

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BackendProfileScreen(
    user: ChatUser,
    state: BackendProfileUiState,
    onRefresh: () -> Unit,
    onSave: (displayName: String, bio: String, phoneNumber: String) -> Unit,
    onUploadAvatar: (BackendAvatarFile) -> Unit,
    onLoadAvatar: suspend (BackendUserProfile) -> ByteArray?,
    onSetPresence: (String) -> Unit = {},
    onOpenSocial: () -> Unit,
    onOpenChats: () -> Unit,
    onOpenNotifications: () -> Unit = {},
    onSignOut: () -> Unit,
    unreadNotificationsCount: Int = 0,
    pendingRequestsCount: Int = 0,
    unreadChatsCount: Int = 0,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val currentProfile = state.profile

    var isEditing by remember { mutableStateOf(false) }
    var displayName by remember(currentProfile?.displayName) { mutableStateOf(currentProfile?.displayName.orEmpty()) }
    var bio by remember(currentProfile?.bio) { mutableStateOf(currentProfile?.bio.orEmpty()) }
    var phone by remember(currentProfile?.phoneNumber) { mutableStateOf(currentProfile?.phoneNumber.orEmpty()) }
    var userStatus by remember(currentProfile?.status) {
        mutableStateOf(UserPresenceStatus.fromString(currentProfile?.status))
    }

    // Exit editing mode once save completes without error
    var wasSaving by remember { mutableStateOf(false) }
    LaunchedEffect(state.saving, state.error) {
        if (wasSaving && !state.saving && state.error == null) {
            isEditing = false
        }
        wasSaving = state.saving
    }

    // Settings dummy toggles for rich UX
    var notifsEnabled by remember { mutableStateOf(true) }
    var readReceiptsEnabled by remember { mutableStateOf(true) }
    var showSignOutConfirm by remember { mutableStateOf(false) }

    // Live avatar bytes from backend
    val avatarBytes by produceState<ByteArray?>(initialValue = null, currentProfile, state.avatarUploadVersion) {
        value = if (currentProfile != null) runCatching { onLoadAvatar(currentProfile) }.getOrNull() else null
    }

    val avatarBitmap = remember(avatarBytes) {
        avatarBytes?.let { BitmapFactory.decodeByteArray(it, 0, it.size) }
    }

    // Photo picker launcher
    val pickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri: Uri? ->
        if (uri != null) {
            val contentResolver = context.contentResolver
            val type = contentResolver.getType(uri) ?: "image/jpeg"
            val bytes = contentResolver.openInputStream(uri)?.use { it.readBytes() }
            if (bytes != null && bytes.isNotEmpty()) {
                val fileName = uri.lastPathSegment?.substringAfterLast('/') ?: "avatar.jpg"
                onUploadAvatar(BackendAvatarFile(fileName = fileName, mediaType = type, bytes = bytes))
            }
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        "Hồ sơ & Cài đặt",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onBackground
                    )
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
                selectedTab = 3,
                onSelectTab = { index ->
                    when (index) {
                        0 -> onOpenChats()
                        1 -> onOpenSocial()
                        2 -> onOpenNotifications()
                        3 -> {} // Already on Profile
                    }
                },
                pendingRequestsCount = pendingRequestsCount,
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
                .padding(padding),
        ) {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(horizontal = 20.dp, vertical = 16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                // Error / Info Notices
                if (state.error != null) {
                    item { ChatFlowNotice(state.error, isError = true) }
                }
                if (state.info != null) {
                    item { ChatFlowNotice(state.info, isError = false) }
                }

                // Profile Avatar Header Card
                item {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(ChatFlowTokens.radiusLarge),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 24.dp, horizontal = 16.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            // Avatar with Camera Badge
                            Box(contentAlignment = Alignment.BottomEnd) {
                                if (avatarBitmap != null) {
                                    Image(
                                        bitmap = avatarBitmap.asImageBitmap(),
                                        contentDescription = "Ảnh đại diện",
                                        modifier = Modifier
                                            .size(92.dp)
                                            .clip(CircleShape)
                                            .border(2.dp, MaterialTheme.colorScheme.primary, CircleShape),
                                        contentScale = ContentScale.Crop
                                    )
                                } else {
                                    ChatFlowAvatar(
                                        label = displayName.ifBlank { user.displayName },
                                        size = 92.dp,
                                        status = userStatus
                                    )
                                }

                                // Camera Button
                                Surface(
                                    shape = CircleShape,
                                    color = MaterialTheme.colorScheme.primary,
                                    contentColor = MaterialTheme.colorScheme.onPrimary,
                                    modifier = Modifier
                                        .size(32.dp)
                                        .clip(CircleShape)
                                        .clickable {
                                            pickerLauncher.launch(
                                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                            )
                                        }
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        if (state.uploadingAvatar) {
                                            CircularProgressIndicator(
                                                modifier = Modifier.size(16.dp),
                                                color = MaterialTheme.colorScheme.onPrimary,
                                                strokeWidth = 2.dp
                                            )
                                        } else {
                                            Icon(
                                                Icons.Outlined.PhotoCamera,
                                                contentDescription = "Đổi ảnh đại diện",
                                                modifier = Modifier.size(17.dp)
                                            )
                                        }
                                    }
                                }
                            }

                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(
                                    displayName.ifBlank { user.displayName },
                                    style = MaterialTheme.typography.titleLarge,
                                    fontWeight = FontWeight.Bold
                                )
                                if (currentProfile?.username != null) {
                                    Text(
                                        "@${currentProfile.username}",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }
                                Text(
                                    user.email,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }

                            // Presence Status Selector Row
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.padding(top = 4.dp)
                            ) {
                                val statuses = listOf(
                                    UserPresenceStatus.ONLINE to "Trực tuyến",
                                    UserPresenceStatus.BUSY to "Bận",
                                    UserPresenceStatus.OFFLINE to "Ngoại tuyến"
                                )
                                statuses.forEach { (st, label) ->
                                    val selected = userStatus == st
                                    val color = when (st) {
                                        UserPresenceStatus.ONLINE -> ChatFlowTokens.statusOnline
                                        UserPresenceStatus.BUSY -> ChatFlowTokens.statusBusy
                                        UserPresenceStatus.OFFLINE -> ChatFlowTokens.statusOffline
                                    }
                                    Box(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(ChatFlowTokens.radiusPill))
                                            .background(if (selected) color.copy(alpha = 0.2f) else MaterialTheme.colorScheme.surfaceVariant)
                                            .border(1.dp, if (selected) color else Color.Transparent, RoundedCornerShape(ChatFlowTokens.radiusPill))
                                            .clickable {
                                                userStatus = st
                                                onSetPresence(st.name)
                                            }
                                            .padding(horizontal = 10.dp, vertical = 6.dp)
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                                        ) {
                                            Box(Modifier.size(7.dp).background(color, CircleShape))
                                            Text(label, style = MaterialTheme.typography.labelSmall, color = if (selected) color else MaterialTheme.colorScheme.onSurfaceVariant, fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // Profile Information Card: View Mode or Edit Mode
                item {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(ChatFlowTokens.radiusLarge),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(18.dp),
                            verticalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            if (!isEditing) {
                                // VIEW ONLY MODE
                                ChatFlowSectionHeading(
                                    title = "Thông tin cá nhân",
                                    actionLabel = "Chỉnh sửa",
                                    onAction = {
                                        displayName = currentProfile?.displayName ?: user.displayName
                                        bio = currentProfile?.bio.orEmpty()
                                        phone = currentProfile?.phoneNumber.orEmpty()
                                        isEditing = true
                                    }
                                )

                                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                    ProfileInfoRow(
                                        label = "Tên hiển thị",
                                        value = currentProfile?.displayName ?: user.displayName
                                    )
                                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                                    ProfileInfoRow(
                                        label = "Tên người dùng (Username)",
                                        value = currentProfile?.username?.let { "@$it" } ?: "Chưa đặt"
                                    )
                                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                                    ProfileInfoRow(
                                        label = "Email",
                                        value = user.email
                                    )
                                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                                    ProfileInfoRow(
                                        label = "Tiểu sử (Bio)",
                                        value = currentProfile?.bio?.takeIf(String::isNotBlank) ?: "Chưa có tiểu sử"
                                    )
                                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                                    ProfileInfoRow(
                                        label = "Số điện thoại",
                                        value = currentProfile?.phoneNumber?.takeIf(String::isNotBlank) ?: "Chưa cập nhật"
                                    )
                                }
                            } else {
                                // EDIT MODE
                                ChatFlowSectionHeading(
                                    title = "Chỉnh sửa hồ sơ",
                                    supportingText = "Cập nhật thông tin công khai của bạn"
                                )

                                OutlinedTextField(
                                    value = displayName,
                                    onValueChange = { displayName = it },
                                    label = { Text("Tên hiển thị *") },
                                    singleLine = true,
                                    shape = RoundedCornerShape(ChatFlowTokens.radiusMedium),
                                    modifier = Modifier.fillMaxWidth(),
                                    colors = OutlinedTextFieldDefaults.colors(
                                        focusedContainerColor = MaterialTheme.colorScheme.surfaceVariant,
                                        unfocusedContainerColor = MaterialTheme.colorScheme.surfaceVariant,
                                    )
                                )

                                OutlinedTextField(
                                    value = bio,
                                    onValueChange = { bio = it },
                                    label = { Text("Tiểu sử (Bio)") },
                                    maxLines = 3,
                                    shape = RoundedCornerShape(ChatFlowTokens.radiusMedium),
                                    modifier = Modifier.fillMaxWidth(),
                                    placeholder = { Text("Chia sẻ một chút về bản thân bạn...") },
                                    colors = OutlinedTextFieldDefaults.colors(
                                        focusedContainerColor = MaterialTheme.colorScheme.surfaceVariant,
                                        unfocusedContainerColor = MaterialTheme.colorScheme.surfaceVariant,
                                    )
                                )

                                OutlinedTextField(
                                    value = phone,
                                    onValueChange = { phone = it },
                                    label = { Text("Số điện thoại") },
                                    singleLine = true,
                                    shape = RoundedCornerShape(ChatFlowTokens.radiusMedium),
                                    modifier = Modifier.fillMaxWidth(),
                                    placeholder = { Text("+84 901 234 567") },
                                    colors = OutlinedTextFieldDefaults.colors(
                                        focusedContainerColor = MaterialTheme.colorScheme.surfaceVariant,
                                        unfocusedContainerColor = MaterialTheme.colorScheme.surfaceVariant,
                                    )
                                )

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    OutlinedButton(
                                        onClick = {
                                            isEditing = false
                                            displayName = currentProfile?.displayName ?: user.displayName
                                            bio = currentProfile?.bio.orEmpty()
                                            phone = currentProfile?.phoneNumber.orEmpty()
                                        },
                                        shape = RoundedCornerShape(ChatFlowTokens.radiusMedium),
                                        modifier = Modifier.weight(1f).height(48.dp)
                                    ) {
                                        Text("Hủy")
                                    }

                                    Button(
                                        onClick = { onSave(displayName.trim(), bio.trim(), phone.trim()) },
                                        enabled = !state.saving && displayName.isNotBlank(),
                                        shape = RoundedCornerShape(ChatFlowTokens.radiusMedium),
                                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
                                        modifier = Modifier.weight(1f).height(48.dp)
                                    ) {
                                        if (state.saving) {
                                            CircularProgressIndicator(
                                                modifier = Modifier.size(20.dp),
                                                color = MaterialTheme.colorScheme.onPrimary,
                                                strokeWidth = 2.dp
                                            )
                                        } else {
                                            Icon(Icons.Outlined.Save, contentDescription = null, modifier = Modifier.size(18.dp))
                                            Spacer(Modifier.width(6.dp))
                                            Text("Lưu", fontWeight = FontWeight.Bold)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // Preferences / Settings Section
                item {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(ChatFlowTokens.radiusLarge),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(18.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            ChatFlowSectionHeading(title = "Cài đặt ứng dụng")

                            Row(
                                Modifier.fillMaxWidth().padding(vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Icon(Icons.Outlined.Notifications, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                                    Column {
                                        Text("Thông báo đẩy", fontWeight = FontWeight.Medium, style = MaterialTheme.typography.bodyMedium)
                                        Text("Nhận thông báo khi có tin nhắn mới", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                }
                                Switch(
                                    checked = notifsEnabled,
                                    onCheckedChange = { notifsEnabled = it },
                                    colors = SwitchDefaults.colors(checkedThumbColor = MaterialTheme.colorScheme.primary)
                                )
                            }

                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                            Row(
                                Modifier.fillMaxWidth().padding(vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Icon(Icons.Outlined.Check, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                                    Column {
                                        Text("Xác nhận đã xem", fontWeight = FontWeight.Medium, style = MaterialTheme.typography.bodyMedium)
                                        Text("Cho phép đối phương biết khi bạn đọc tin", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                }
                                Switch(
                                    checked = readReceiptsEnabled,
                                    onCheckedChange = { readReceiptsEnabled = it },
                                    colors = SwitchDefaults.colors(checkedThumbColor = MaterialTheme.colorScheme.primary)
                                )
                            }

                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                            Row(
                                Modifier.fillMaxWidth().padding(vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Icon(Icons.Outlined.DarkMode, contentDescription = null, tint = MaterialTheme.colorScheme.secondary)
                                    Column {
                                        Text("Giao diện tối", fontWeight = FontWeight.Medium, style = MaterialTheme.typography.bodyMedium)
                                        Text("Dark Modern Charcoal / Navy (Mặc định)", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                }
                                Switch(
                                    checked = true,
                                    onCheckedChange = {},
                                    enabled = false,
                                    colors = SwitchDefaults.colors(checkedThumbColor = MaterialTheme.colorScheme.secondary)
                                )
                            }
                        }
                    }
                }

                // Sign Out Row
                item {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(ChatFlowTokens.radiusLarge),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { showSignOutConfirm = true }
                                .padding(18.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Icon(
                                Icons.AutoMirrored.Outlined.Logout,
                                contentDescription = "Đăng xuất",
                                tint = MaterialTheme.colorScheme.error
                            )
                            Column {
                                Text(
                                    "Đăng xuất khỏi thiết bị",
                                    style = MaterialTheme.typography.bodyLarge,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.error
                                )
                                Text(
                                    "Xóa phiên đăng nhập trên thiết bị này",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    // Sign Out Confirmation Dialog
    if (showSignOutConfirm) {
        AlertDialog(
            onDismissRequest = { showSignOutConfirm = false },
            title = { Text("Đăng xuất?", fontWeight = FontWeight.Bold) },
            text = { Text("Phiên đăng nhập trên thiết bị này sẽ kết thúc. Bạn có thể đăng nhập lại bất kỳ lúc nào.") },
            confirmButton = {
                TextButton(onClick = {
                    showSignOutConfirm = false
                    onSignOut()
                }) {
                    Text("Đăng xuất", color = MaterialTheme.colorScheme.error, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showSignOutConfirm = false }) { Text("Hủy") }
            },
            containerColor = MaterialTheme.colorScheme.surface,
        )
    }
}

@Composable
private fun ProfileInfoRow(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
    }
}
