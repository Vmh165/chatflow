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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AddComment
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import java.text.DateFormat
import java.util.Date

@Composable
fun DemoHomeScreen(
    state: DemoUiState,
    onSelectTab: (DemoTab) -> Unit,
    onQueryChange: (String) -> Unit,
    onSearch: () -> Unit,
    onNewConversation: () -> Unit,
    onOpenProfile: () -> Unit,
    onOpenConversation: (String) -> Unit,
) {
    val conversations = state.conversations
        .filter { row -> state.query.isBlank() || row.title.contains(state.query, true) || row.lastMessage.contains(state.query, true) }
        .sortedByDescending { it.updatedAt }
    DemoScaffold(
        title = "Tin nhắn",
        subtitle = "Không gian trò chuyện demo",
        selectedTab = DemoTab.CHATS,
        onSelectTab = onSelectTab,
        actions = {
            IconButton(onClick = onSearch) { Icon(Icons.Outlined.Search, contentDescription = "Tìm kiếm") }
            IconButton(onClick = onNewConversation) { Icon(Icons.Outlined.AddComment, contentDescription = "Bắt đầu cuộc trò chuyện") }
            IconButton(onClick = onOpenProfile) { DemoAvatar(state.profileName, size = 34.dp) }
        },
    ) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(horizontal = 18.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item { DemoNotice(state.notice) }
            item {
                DemoSearchField(state.query, onValueChange = onQueryChange, placeholder = "Tìm tin nhắn", modifier = Modifier.fillMaxWidth())
            }
            item {
                DemoStatusPill("DEMO PREVIEW · KHÔNG KẾT NỐI SERVER")
            }
            item {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    DemoSectionTitle("Gần đây")
                    Text("${conversations.size} cuộc trò chuyện", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            if (conversations.isEmpty()) {
                item { DemoEmptyState("Không tìm thấy cuộc trò chuyện", "Thử tên người trò chuyện hoặc một từ trong tin nhắn.", "Xóa tìm kiếm", { onQueryChange("") }) }
            } else items(conversations, key = { it.id }) { conversation ->
                ConversationCard(conversation, onClick = { onOpenConversation(conversation.id) })
            }
            item {
                DemoCard(Modifier.fillMaxWidth().clickable(onClick = onNewConversation)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Surface(shape = MaterialTheme.shapes.small, color = MaterialTheme.colorScheme.primaryContainer) {
                            Icon(Icons.Outlined.AddComment, contentDescription = null, modifier = Modifier.padding(11.dp), tint = MaterialTheme.colorScheme.primary)
                        }
                        Spacer(Modifier.width(12.dp))
                        Column {
                            Text("Bắt đầu cuộc trò chuyện", fontWeight = FontWeight.SemiBold)
                            Text("Tìm một người bạn trong danh sách demo.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ConversationCard(conversation: DemoConversation, onClick: () -> Unit) {
    DemoCard(Modifier.fillMaxWidth().clickable(onClick = onClick)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            DemoAvatar(conversation.title, size = 54.dp, online = conversation.online)
            Spacer(Modifier.width(13.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(conversation.title, modifier = Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(conversation.updatedAt)), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Text(conversation.lastMessage, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (conversation.unread > 0) {
                Spacer(Modifier.width(9.dp))
                Surface(shape = MaterialTheme.shapes.small, color = MaterialTheme.colorScheme.primary) {
                    Text("${conversation.unread}", modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onPrimary, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}
