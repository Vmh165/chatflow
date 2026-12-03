package com.chatflow.android.feature.demo

import android.graphics.BitmapFactory
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
fun DemoProfileScreen(
    state: DemoUiState,
    onSelectTab: (DemoTab) -> Unit,
    onBack: () -> Unit,
    onBeginEdit: () -> Unit,
    onNameChange: (String) -> Unit,
    onBioChange: (String) -> Unit,
    onPhoneChange: (String) -> Unit,
    onAvatarChange: (String?) -> Unit,
    onSave: () -> Unit,
    onCancel: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    val avatarUri = if (state.editingProfile) state.editAvatarUri else state.profileAvatarUri
    val context = LocalContext.current
    var avatarBitmap by remember(avatarUri) { mutableStateOf<android.graphics.Bitmap?>(null) }
    LaunchedEffect(avatarUri) {
        avatarBitmap = if (avatarUri == null) null else withContext(Dispatchers.IO) {
            runCatching {
                val uri = Uri.parse(avatarUri)
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
                var sampleSize = 1
                while (bounds.outWidth / sampleSize > 512 || bounds.outHeight / sampleSize > 512) sampleSize *= 2
                val options = BitmapFactory.Options().apply { inSampleSize = sampleSize }
                context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, options) }
            }.getOrNull()
        }
    }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri -> uri?.let { onAvatarChange(it.toString()) } }

    DemoScaffold(
        title = "Hồ sơ", subtitle = "Thông tin cá nhân · chỉ lưu trong demo",
        actions = { IconButton(onClick = onOpenSettings) { Icon(Icons.Outlined.Settings, contentDescription = "Cài đặt") } },
        selectedTab = DemoTab.PROFILE, onSelectTab = onSelectTab,
    ) { padding ->
        LazyColumn(Modifier.fillMaxSize().padding(padding), contentPadding = PaddingValues(18.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            item { DemoNotice(state.notice) }
            item {
                DemoCard(Modifier.fillMaxWidth()) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (avatarBitmap != null) Image(avatarBitmap!!.asImageBitmap(), contentDescription = "Ảnh đại diện demo", modifier = Modifier.size(78.dp).clip(CircleShape))
                        else DemoAvatar(state.profileName, size = 78.dp)
                        Spacer(Modifier.size(14.dp))
                        Column(Modifier.weight(1f)) {
                            Text(state.profileName, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                            Text("@${state.profileUsername}", color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(state.profileEmail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        if (!state.editingProfile) IconButton(onClick = onBeginEdit) { Icon(Icons.Outlined.Edit, contentDescription = "Chỉnh sửa hồ sơ") }
                    }
                    if (state.editingProfile) {
                        Spacer(Modifier.height(12.dp))
                        DemoOutlinedAction("Chọn ảnh từ thiết bị", {
                            picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                        })
                        if (state.editAvatarUri != null) DemoOutlinedAction("Gỡ ảnh", { onAvatarChange(null) })
                        OutlinedTextField(state.editName, onNameChange, modifier = Modifier.fillMaxWidth(), label = { Text("Tên hiển thị") }, singleLine = true)
                        Spacer(Modifier.height(8.dp))
                        OutlinedTextField(state.editBio, onBioChange, modifier = Modifier.fillMaxWidth(), label = { Text("Giới thiệu") }, minLines = 2)
                        Spacer(Modifier.height(8.dp))
                        OutlinedTextField(state.editPhone, onPhoneChange, modifier = Modifier.fillMaxWidth(), label = { Text("Số điện thoại") }, singleLine = true)
                        state.profileError?.let { Spacer(Modifier.height(8.dp)); DemoNotice(it, isError = true) }
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                            DemoOutlinedAction("Hủy", onCancel)
                            DemoPrimaryButton("Lưu thay đổi", onSave)
                        }
                        Text("Ảnh chỉ hiển thị trong bản xem trước; không tải lên máy chủ.", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    } else {
                        Spacer(Modifier.height(14.dp))
                        Text(state.profileBio.ifBlank { "Chưa có phần giới thiệu." }, style = MaterialTheme.typography.bodyMedium)
                        Spacer(Modifier.height(8.dp))
                        Text("Điện thoại  ·  ${state.profilePhone.ifBlank { "Chưa cung cấp" }}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
            item {
                DemoCard(Modifier.fillMaxWidth()) {
                    DemoSectionTitle("Chế độ xem trước")
                    Text("Mọi thay đổi ở đây chỉ nằm trong state demo trên thiết bị. Không đăng nhập, đồng bộ hoặc gọi API.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    DemoPrimaryButton("Mở cài đặt", onOpenSettings, Modifier.fillMaxWidth().padding(top = 12.dp))
                }
            }
        }
    }
}

@Composable
fun DemoPersonProfileScreen(person: DemoPerson?, isFriend: Boolean, requestSent: Boolean, onBack: () -> Unit, onStartChat: () -> Unit, onSendRequest: () -> Unit) {
    DemoScaffold(title = person?.name ?: "Hồ sơ", onBack = onBack) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
            DemoAvatar(person?.name.orEmpty(), size = 96.dp, online = person?.online == true)
            Spacer(Modifier.height(14.dp))
            Text(person?.name ?: "Không tìm thấy người dùng", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
            Text(person?.let { "@${it.username}" }.orEmpty(), color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(if (person?.online == true) "Đang hoạt động" else "Ngoại tuyến", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(18.dp))
            if (isFriend) DemoPrimaryButton("Nhắn tin", onStartChat, Modifier.fillMaxWidth())
            else DemoPrimaryButton(if (requestSent) "Đã gửi lời mời" else "Gửi lời mời kết bạn", onSendRequest, Modifier.fillMaxWidth(), enabled = !requestSent)
        }
    }
}
