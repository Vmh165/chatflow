package com.chatflow.android.feature.demo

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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

@Composable
fun DemoGroupsScreen(
    state: DemoUiState,
    group: DemoGroup?,
    onSelectTab: (DemoTab) -> Unit,
    onBack: () -> Unit,
    onCreate: () -> Unit,
    onOpenGroup: (String) -> Unit,
    onOpenMenu: () -> Unit,
    onEditGroup: () -> Unit,
    onGroupNameChange: (String) -> Unit,
    onSaveGroupName: () -> Unit,
    onCloseDialog: () -> Unit,
    onOpenGroupChat: (String) -> Unit,
) {
    val details = state.screen == DemoScreen.GROUP_DETAIL
    DemoScaffold(
        title = if (details) group?.name ?: "Thông tin nhóm" else "Nhóm",
        subtitle = if (details) "${group?.members?.size ?: 0} thành viên · Dữ liệu demo" else "Cùng nhau trò chuyện và chia sẻ",
        onBack = if (details) onBack else null,
        selectedTab = if (details) null else DemoTab.GROUPS,
        onSelectTab = onSelectTab,
        actions = {
            if (details) IconButton(onClick = onOpenMenu) { Icon(Icons.Outlined.MoreVert, contentDescription = "Quản lý nhóm") }
            else IconButton(onClick = onCreate) { Icon(Icons.Outlined.Add, contentDescription = "Tạo nhóm demo") }
        },
    ) { padding ->
        if (!details) {
            LazyColumn(Modifier.fillMaxSize().padding(padding), contentPadding = PaddingValues(horizontal = 18.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                item { DemoNotice(state.notice) }
                item { DemoSectionTitle("Cuộc trò chuyện nhóm", "Tạo nhóm", onCreate) }
                if (state.groups.isEmpty()) item { DemoEmptyState("Chưa có nhóm", "Tạo nhóm demo đầu tiên để bắt đầu.", "Tạo nhóm", onCreate) }
                items(state.groups, key = { it.id }) { item ->
                    DemoCard(Modifier.fillMaxWidth().clickable { onOpenGroup(item.id) }) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            DemoAvatar(item.name, size = 54.dp)
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text(item.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(item.description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                Text("${item.members.size} thành viên", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                            }
                        }
                    }
                }
            }
        } else {
            LazyColumn(Modifier.fillMaxSize().padding(padding), contentPadding = PaddingValues(horizontal = 18.dp, vertical = 14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                item { DemoNotice(state.notice) }
                item {
                    DemoCard(Modifier.fillMaxWidth()) {
                        DemoAvatar(group?.name.orEmpty(), size = 78.dp)
                        Spacer(Modifier.height(7.dp))
                        Text(group?.name.orEmpty(), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                        Text(group?.description.orEmpty(), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                item {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        DemoSectionTitle("Thành viên")
                        Text("${group?.members?.size ?: 0}", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                items(group?.members.orEmpty(), key = { it.person.id }) { member ->
                    DemoCard(Modifier.fillMaxWidth()) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            DemoAvatar(member.person.name, size = 44.dp, online = member.person.online)
                            Spacer(Modifier.width(11.dp))
                            Column(Modifier.weight(1f)) {
                                Text(member.person.name, fontWeight = FontWeight.SemiBold)
                                Text("@${member.person.username}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            DemoStatusPill(member.role)
                        }
                    }
                }
                item { DemoPrimaryButton("Mở trò chuyện nhóm", { group?.let { onOpenGroupChat(it.id) } }, Modifier.fillMaxWidth()) }
            }
        }
    }

    if (state.dialog == DemoDialog.GROUP_MENU) AlertDialog(
        onDismissRequest = onCloseDialog,
        title = { Text("Quản lý nhóm") },
        text = { Text("Đổi tên nhóm trong dữ liệu demo hoặc mở trò chuyện.") },
        confirmButton = { TextButton(onClick = onEditGroup) { Text("Đổi tên") } },
        dismissButton = { Row {
            TextButton(onClick = { group?.let { onOpenGroupChat(it.id) } }) { Text("Mở chat") }
            TextButton(onClick = onCloseDialog) { Text("Đóng") }
        } },
    )
    if (state.dialog == DemoDialog.EDIT_GROUP) AlertDialog(
        onDismissRequest = onCloseDialog,
        title = { Text("Đổi tên nhóm") },
        text = { OutlinedTextField(state.groupNameDraft, onGroupNameChange, label = { Text("Tên nhóm") }, singleLine = true) },
        confirmButton = { TextButton(onClick = onSaveGroupName) { Text("Lưu") } },
        dismissButton = { TextButton(onClick = onCloseDialog) { Text("Hủy") } },
    )
}
