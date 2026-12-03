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
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Message
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

@Composable
fun DemoFriendsScreen(
    state: DemoUiState,
    person: DemoPerson?,
    onSelectTab: (DemoTab) -> Unit,
    onBack: () -> Unit,
    onQueryChange: (String) -> Unit,
    onSendRequest: (String) -> Unit,
    onAccept: (String) -> Unit,
    onReject: (String) -> Unit,
    onCancel: (String) -> Unit,
    onOpenPerson: (String) -> Unit,
    onStartChat: (String) -> Unit,
) {
    if (state.screen == DemoScreen.PERSON_PROFILE) {
        FriendDemoProfile(state, person, onBack, onSendRequest, onStartChat)
        return
    }
    var selectedFilter by rememberSaveable { mutableIntStateOf(0) }
    val title = if (state.screen == DemoScreen.SEARCH) "Tìm bạn bè" else "Bạn bè"
    val sourcePeople = if (state.screen == DemoScreen.SEARCH || selectedFilter != 0) state.people else state.friends
    val filteredPeople = sourcePeople.filter { it.name.contains(state.friendQuery, true) || it.username.contains(state.friendQuery.removePrefix("@"), true) }
    DemoScaffold(
        title = title,
        subtitle = "Tìm người mới và quản lý kết nối demo",
        onBack = if (state.screen == DemoScreen.SEARCH) onBack else null,
        selectedTab = if (state.screen == DemoScreen.FRIENDS) DemoTab.FRIENDS else null,
        onSelectTab = onSelectTab,
    ) { padding ->
        LazyColumn(
            Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(horizontal = 18.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item { DemoNotice(state.notice) }
            item {
                DemoSearchField(state.friendQuery, onQueryChange, "Tìm theo tên hoặc username", Modifier.fillMaxWidth())
            }
            if (state.screen == DemoScreen.FRIENDS) item {
                Row(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                    listOf("Bạn bè", "Đã nhận", "Đã gửi").forEachIndexed { index, label ->
                        val count = when (index) { 0 -> state.friends.size; 1 -> state.incomingRequests.size; else -> state.sentRequests.size }
                        FilterChip(selected = selectedFilter == index, onClick = { selectedFilter = index }, label = { Text("$label $count") })
                    }
                }
            }
            when {
                selectedFilter == 1 && state.screen == DemoScreen.FRIENDS -> {
                    item { DemoSectionTitle("Lời mời đã nhận") }
                    if (state.incomingRequests.isEmpty()) item { DemoEmptyState("Không có lời mời mới", "Khi có lời mời, bạn sẽ thấy tại đây.") }
                    items(state.incomingRequests, key = { it.id }) { request ->
                        DemoRequestCard(request, onOpen = { onOpenPerson(request.person.id) }, onAccept = { onAccept(request.id) }, onReject = { onReject(request.id) })
                    }
                }
                selectedFilter == 2 && state.screen == DemoScreen.FRIENDS -> {
                    item { DemoSectionTitle("Lời mời đã gửi") }
                    if (state.sentRequests.isEmpty()) item { DemoEmptyState("Chưa có lời mời đang chờ", "Tìm một người để gửi lời mời kết bạn.") }
                    items(state.sentRequests, key = { it.id }) { request ->
                        DemoRequestCard(request, onOpen = { onOpenPerson(request.person.id) }, onCancel = { onCancel(request.id) })
                    }
                }
                else -> {
                    item { DemoSectionTitle(if (state.screen == DemoScreen.SEARCH) "Kết quả demo" else "Kết nối của bạn") }
                    if (filteredPeople.isEmpty()) item { DemoEmptyState("Chưa có kết quả", "Thử tìm bằng một tên khác.") }
                    items(filteredPeople, key = { it.id }) { p ->
                        val isFriend = state.friends.any { it.id == p.id }
                        val sent = state.sentRequests.any { it.person.id == p.id }
                        DemoPersonCard(p, isFriend, sent, onOpen = { onOpenPerson(p.id) }, onAction = { if (isFriend) onStartChat(p.id) else onSendRequest(p.id) })
                    }
                }
            }
        }
    }
}

@Composable
private fun DemoPersonCard(person: DemoPerson, isFriend: Boolean, requestSent: Boolean, onOpen: () -> Unit, onAction: () -> Unit) {
    DemoCard(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            DemoAvatar(person.name, size = 48.dp, online = person.online, modifier = Modifier.clickable(onClick = onOpen))
            Spacer(Modifier.width(11.dp))
            Column(Modifier.weight(1f).clickable(onClick = onOpen), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(person.name, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text("@${person.username} · ${if (person.online) "Đang hoạt động" else "Ngoại tuyến"}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            DemoOutlinedAction(when { isFriend -> "Nhắn tin"; requestSent -> "Đã gửi"; else -> "Kết bạn" }, onAction, enabled = !requestSent)
        }
    }
}

@Composable
private fun DemoRequestCard(request: DemoRequest, onOpen: () -> Unit, onAccept: (() -> Unit)? = null, onReject: (() -> Unit)? = null, onCancel: (() -> Unit)? = null) {
    DemoCard(Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            DemoAvatar(request.person.name, size = 46.dp, online = request.person.online, modifier = Modifier.clickable(onClick = onOpen))
            Spacer(Modifier.width(11.dp))
            Column(Modifier.weight(1f).clickable(onClick = onOpen)) {
                Text(request.person.name, fontWeight = FontWeight.SemiBold)
                Text("@${request.person.username}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.End) {
            onReject?.let { DemoOutlinedAction("Từ chối", it) }
            onAccept?.let { DemoPrimaryButton("Chấp nhận", it) }
            onCancel?.let { DemoOutlinedAction("Thu hồi lời mời", it) }
        }
    }
}

@Composable
private fun FriendDemoProfile(state: DemoUiState, person: DemoPerson?, onBack: () -> Unit, onSendRequest: (String) -> Unit, onStartChat: (String) -> Unit) {
    val isFriend = person != null && state.friends.any { it.id == person.id }
    val requestSent = person != null && state.sentRequests.any { it.person.id == person.id }
    DemoScaffold(title = "Hồ sơ", onBack = onBack) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(14.dp)) {
            DemoAvatar(person?.name.orEmpty(), size = 104.dp, online = person?.online == true)
            Text(person?.name ?: "Người dùng demo", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
            Text("@${person?.username.orEmpty()}", color = MaterialTheme.colorScheme.onSurfaceVariant)
            DemoStatusPill(if (person?.online == true) "ĐANG HOẠT ĐỘNG" else "NGOẠI TUYẾN")
            DemoNotice("Hồ sơ mẫu trong UI preview; không tải dữ liệu máy chủ.")
            if (person != null) {
                if (isFriend) DemoPrimaryButton("Nhắn tin", { onStartChat(person.id) }, Modifier.fillMaxWidth())
                else DemoPrimaryButton(if (requestSent) "Đã gửi lời mời" else "Kết bạn", { onSendRequest(person.id) }, Modifier.fillMaxWidth(), enabled = !requestSent)
            }
        }
    }
}
