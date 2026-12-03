package com.chatflow.android.feature.demo

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.DoneAll
import androidx.compose.material.icons.outlined.Group
import androidx.compose.material.icons.outlined.MarkChatUnread
import androidx.compose.material.icons.outlined.NotificationsNone
import androidx.compose.material.icons.outlined.PersonAddAlt1
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.ui.Alignment
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

@Composable
fun DemoNotificationsScreen(
    state: DemoUiState,
    onSelectTab: (DemoTab) -> Unit,
    onOpenNotification: (String) -> Unit,
    onMarkAllRead: () -> Unit,
) {
    val unreadCount = state.notifications.count { it.unread }
    DemoScaffold(
        title = "Thông báo",
        subtitle = if (unreadCount == 0) "Bạn đã xem tất cả" else "$unreadCount thông báo chưa đọc",
        selectedTab = DemoTab.NOTIFICATIONS,
        onSelectTab = onSelectTab,
        actions = {
            IconButton(onClick = onMarkAllRead, enabled = unreadCount > 0) {
                Icon(Icons.Outlined.DoneAll, contentDescription = "Đánh dấu tất cả đã đọc")
            }
        },
    ) { padding ->
        LazyColumn(Modifier.fillMaxSize().padding(padding), contentPadding = PaddingValues(horizontal = 18.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(11.dp)) {
            item { DemoNotice(state.notice) }
            item { DemoStatusPill("THÔNG BÁO DEMO · CHỈ CẬP NHẬT TRÊN MÀN HÌNH") }
            if (state.notifications.isEmpty()) item { DemoEmptyState("Chưa có thông báo", "Các cập nhật mới sẽ xuất hiện tại đây.") }
            items(state.notifications, key = { it.id }) { notification ->
                DemoCard(Modifier.fillMaxWidth().clickable { onOpenNotification(notification.id) }) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        val icon = when (notification.kind) {
                            "friend" -> Icons.Outlined.PersonAddAlt1
                            "group" -> Icons.Outlined.Group
                            "message" -> Icons.Outlined.MarkChatUnread
                            else -> Icons.Outlined.NotificationsNone
                        }
                        Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Text(notification.title, fontWeight = FontWeight.SemiBold)
                            Text(notification.detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text("Vừa xong", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        if (notification.unread) DemoStatusPill("MỚI")
                    }
                }
            }
        }
    }
}
