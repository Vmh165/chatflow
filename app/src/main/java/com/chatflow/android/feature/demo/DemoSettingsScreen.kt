package com.chatflow.android.feature.demo

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

@Composable
fun DemoSettingsScreen(
    state: DemoUiState,
    onBack: () -> Unit,
    onNotificationsChange: (Boolean) -> Unit,
    onReadReceiptsChange: (Boolean) -> Unit,
    onOnlineStatusChange: (Boolean) -> Unit,
    onSignOut: () -> Unit,
    onConfirmSignOut: () -> Unit,
    onCloseDialog: () -> Unit,
) {
    DemoScaffold(title = "Cài đặt", subtitle = "Tùy chọn bản xem trước", onBack = onBack) { padding ->
        LazyColumn(Modifier.fillMaxSize().padding(padding), contentPadding = PaddingValues(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item { DemoNotice(state.notice) }
            item {
                DemoCard(Modifier.fillMaxWidth()) {
                    Text("Quyền riêng tư & thông báo", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.height(8.dp))
                    DemoSettingSwitch("Thông báo", "Hiển thị trạng thái thông báo trong demo.", state.notificationsEnabled, onNotificationsChange)
                    DemoInlineDivider()
                    DemoSettingSwitch("Xác nhận đã đọc", "Điều khiển cài đặt cục bộ cho bản xem trước.", state.readReceiptsEnabled, onReadReceiptsChange)
                    DemoInlineDivider()
                    DemoSettingSwitch("Trạng thái hoạt động", "Cho phép hiển thị trạng thái online mẫu.", state.onlineStatusEnabled, onOnlineStatusChange)
                }
            }
            item {
                DemoCard(Modifier.fillMaxWidth()) {
                    DemoSectionTitle("Giao diện")
                    Text("Dark / Black · Accent mint", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text("Giao diện áp dụng trên các màn hình của ứng dụng.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            item {
                DemoCard(Modifier.fillMaxWidth()) {
                    DemoSectionTitle("Phiên demo")
                    Text("Phiên này không liên kết tài khoản thật và không gửi dữ liệu ra ngoài.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    DemoRowAction("Đăng xuất khỏi demo", onSignOut, destructive = true)
                }
            }
        }
    }
    if (state.dialog == DemoDialog.SIGN_OUT) AlertDialog(
        onDismissRequest = onCloseDialog,
        title = { Text("Kết thúc phiên demo?") },
        text = { Text("Bạn sẽ quay lại màn hình xem trước đăng nhập. Dữ liệu mẫu khởi tạo lại trong phiên mới.") },
        confirmButton = { TextButton(onClick = onConfirmSignOut) { Text("Đăng xuất") } },
        dismissButton = { TextButton(onClick = onCloseDialog) { Text("Ở lại") } },
    )
}

@Composable
private fun DemoSettingSwitch(title: String, description: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, fontWeight = FontWeight.Medium)
            Text(description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}
