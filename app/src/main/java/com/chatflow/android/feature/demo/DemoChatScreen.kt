package com.chatflow.android.feature.demo

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.Send
import androidx.compose.material.icons.outlined.AttachFile
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Group
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.LocationOn
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.chatflow.android.ui.components.ChatFlowMessageBubble

@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun DemoChatScreen(
    state: DemoUiState,
    conversation: DemoConversation?,
    onBack: () -> Unit,
    onOpenDetails: () -> Unit,
    onDraftChange: (String) -> Unit,
    onSend: () -> Unit,
    onAttachmentMenu: () -> Unit,
    onAttachDemoItem: (String) -> Unit,
    onMessageLongPress: (String, String) -> Unit,
    onEditMessage: () -> Unit,
    onEditDraftChange: (String) -> Unit,
    onSaveEdit: () -> Unit,
    onConfirmDelete: () -> Unit,
    onDeleteMessage: () -> Unit,
    onCloseDialog: () -> Unit,
    onNotice: (String) -> Unit,
) {
    val messages = conversation?.messages.orEmpty()
    val listState = rememberLazyListState()
    val clipboard = LocalClipboardManager.current
    val imagePicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) onAttachDemoItem("Ảnh ${uri.lastPathSegment?.takeLast(16).orEmpty()}")
    }
    LaunchedEffect(conversation?.id, messages.lastOrNull()?.id) {
        if (messages.isNotEmpty()) listState.animateScrollToItem(messages.lastIndex)
    }
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            androidx.compose.material3.TopAppBar(
                title = {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        DemoAvatar(conversation?.title.orEmpty(), size = 40.dp, online = conversation?.online == true)
                        Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                            Text(conversation?.title ?: "Cuộc trò chuyện", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                            Text(conversation?.username ?: "Demo chat", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Quay lại") } },
                actions = {
                    if (conversation?.groupId != null) IconButton(onClick = onOpenDetails) { Icon(Icons.Outlined.Group, contentDescription = "Thông tin nhóm") }
                    else IconButton(onClick = onOpenDetails) { Icon(Icons.Outlined.MoreVert, contentDescription = "Thông tin liên hệ") }
                },
            )
        },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).imePadding()) {
            LazyColumn(
                modifier = Modifier.weight(1f).fillMaxWidth(),
                state = listState,
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                item { DemoStatusPill("TIN NHẮN TRONG BẢN DEMO") }
                item { DemoNotice(state.notice) }
                if (messages.isEmpty()) item { DemoEmptyState("Bắt đầu cuộc trò chuyện", "Gửi tin nhắn đầu tiên. Nội dung chỉ cập nhật trong bản demo.") }
                itemsIndexed(messages, key = { _, message -> message.id }) { index, message ->
                    val previous = messages.getOrNull(index - 1)
                    val showSender = conversation?.groupId != null && previous?.fromMe != message.fromMe
                    Column(Modifier.fillMaxWidth(), horizontalAlignment = if (message.fromMe) Alignment.End else Alignment.Start) {
                        if (showSender) Text(if (message.fromMe) "Bạn" else conversation.title, modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        ChatFlowMessageBubble(
                            text = message.text + if (message.edited) "  · đã sửa" else "",
                            timestampMillis = message.sentAt,
                            outgoing = message.fromMe,
                            modifier = Modifier.pointerInput(message.id) {
                                detectTapGestures(onLongPress = { onMessageLongPress(conversation?.id.orEmpty(), message.id) })
                            },
                        )
                    }
                }
            }
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(7.dp),
            ) {
                IconButton(onClick = onAttachmentMenu) { Icon(Icons.Outlined.AttachFile, contentDescription = "Đính kèm") }
                OutlinedTextField(
                    value = state.messageDraft,
                    onValueChange = onDraftChange,
                    modifier = Modifier.weight(1f),
                    placeholder = { Text("Viết tin nhắn…") },
                    maxLines = 4,
                    shape = MaterialTheme.shapes.large,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                    keyboardActions = KeyboardActions(onSend = { onSend() }),
                )
                IconButton(onClick = onSend, enabled = state.messageDraft.isNotBlank()) {
                    Icon(Icons.AutoMirrored.Outlined.Send, contentDescription = "Gửi", tint = if (state.messageDraft.isNotBlank()) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }

    when (state.dialog) {
        DemoDialog.ATTACHMENT -> AlertDialog(
            onDismissRequest = onCloseDialog,
            title = { Text("Thêm vào cuộc trò chuyện") },
            text = { Text("Tệp sẽ chỉ được thêm vào danh sách tin nhắn demo trên thiết bị.") },
            confirmButton = { TextButton(onClick = { onCloseDialog(); imagePicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }) { Icon(Icons.Outlined.Image, contentDescription = null); Text("  Chọn ảnh") } },
            dismissButton = { Row {
                TextButton(onClick = { onAttachDemoItem("Tài liệu") }) { Text("Tệp demo") }
                TextButton(onClick = { onAttachDemoItem("Vị trí") }) { Icon(Icons.Outlined.LocationOn, contentDescription = null) }
                TextButton(onClick = onCloseDialog) { Text("Đóng") }
            } },
        )
        DemoDialog.MESSAGE_MENU -> {
            val selected = conversation?.messages?.firstOrNull { it.id == state.selectedMessageId }
            AlertDialog(
                onDismissRequest = onCloseDialog,
                title = { Text("Tùy chọn tin nhắn") },
                text = { Text(selected?.text.orEmpty(), maxLines = 3) },
                confirmButton = {
                    Row {
                        TextButton(onClick = { selected?.let { clipboard.setText(AnnotatedString(it.text)); onNotice("Đã chép tin nhắn demo.") }; onCloseDialog() }) {
                            Icon(Icons.Outlined.ContentCopy, contentDescription = null); Text("  Chép")
                        }
                        if (selected?.fromMe == true) TextButton(onClick = onEditMessage) { Icon(Icons.Outlined.Edit, contentDescription = null); Text("  Sửa") }
                        if (selected?.fromMe == true) TextButton(onClick = onConfirmDelete) { Icon(Icons.Outlined.DeleteOutline, contentDescription = null); Text("  Thu hồi") }
                    }
                },
                dismissButton = { TextButton(onClick = onCloseDialog) { Text("Đóng") } },
            )
        }
        DemoDialog.EDIT_MESSAGE -> AlertDialog(
            onDismissRequest = onCloseDialog,
            title = { Text("Sửa tin nhắn demo") },
            text = { OutlinedTextField(state.editMessageDraft, onEditDraftChange, modifier = Modifier.fillMaxWidth(), minLines = 2, maxLines = 4) },
            confirmButton = { TextButton(onClick = onSaveEdit) { Text("Lưu") } },
            dismissButton = { TextButton(onClick = onCloseDialog) { Text("Hủy") } },
        )
        DemoDialog.DELETE_MESSAGE -> AlertDialog(
            onDismissRequest = onCloseDialog,
            title = { Text("Thu hồi tin nhắn?") },
            text = { Text("Tin nhắn sẽ được gỡ khỏi dữ liệu demo trên màn hình này.") },
            confirmButton = { TextButton(onClick = onDeleteMessage) { Text("Thu hồi") } },
            dismissButton = { TextButton(onClick = onCloseDialog) { Text("Giữ lại") } },
        )
        else -> Unit
    }
}
