package com.chatflow.android.ui.components

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Reply
import androidx.compose.material.icons.automirrored.outlined.Send
import androidx.compose.material.icons.outlined.AttachFile
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material.icons.outlined.DoneAll
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Group
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.automirrored.outlined.InsertDriveFile
import androidx.compose.material.icons.outlined.BrokenImage
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.PictureAsPdf
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.ZoomIn
import androidx.compose.material.icons.outlined.NotificationsNone
import androidx.compose.material.icons.outlined.PersonOutline
import androidx.compose.material.icons.outlined.Reply
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.automirrored.outlined.Undo
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.window.Dialog
import com.chatflow.android.data.backend.rememberRemoteBitmap
import com.chatflow.android.data.backend.rememberRemoteBitmapState
import java.util.Locale
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.chatflow.android.ui.theme.ChatFlowTokens
import java.text.DateFormat
import java.util.Date

enum class UserPresenceStatus {
    ONLINE, BUSY, OFFLINE;

    companion object {
        fun fromString(value: String?): UserPresenceStatus = when (value?.uppercase()) {
            "ONLINE" -> ONLINE
            "BUSY" -> BUSY
            else -> OFFLINE
        }
    }
}

enum class MessageDeliveryStatus {
    SENDING, SENT, DELIVERED, READ
}

@Composable
fun ChatFlowAvatar(
    label: String,
    modifier: Modifier = Modifier,
    size: Dp = 48.dp,
    online: Boolean? = null,
    status: UserPresenceStatus? = if (online == true) UserPresenceStatus.ONLINE else if (online == false) UserPresenceStatus.OFFLINE else null,
) {
    val initials = label.trim().split(Regex("\\s+")).filter(String::isNotBlank)
        .take(2).joinToString("") { it.first().uppercase() }.ifBlank { "C" }

    val statusColor = when (status) {
        UserPresenceStatus.ONLINE -> ChatFlowTokens.statusOnline
        UserPresenceStatus.BUSY -> ChatFlowTokens.statusBusy
        UserPresenceStatus.OFFLINE -> ChatFlowTokens.statusOffline
        null -> null
    }

    Box(modifier.size(size)) {
        Surface(
            modifier = Modifier.matchParentSize(),
            shape = CircleShape,
            color = MaterialTheme.colorScheme.primaryContainer,
            contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
            tonalElevation = 2.dp,
        ) {
            Box(contentAlignment = Alignment.Center) {
                Text(
                    text = initials,
                    fontSize = (size.value * 0.38f).sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                )
            }
        }
        if (statusColor != null) {
            Box(
                Modifier
                    .align(Alignment.BottomEnd)
                    .size(size * 0.28f)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.background)
                    .padding(2.dp)
                    .background(statusColor, CircleShape)
            )
        }
    }
}

/**
 * Avatar composable that loads an image from [avatarUrl] using Bearer token auth.
 * Falls back to initials [ChatFlowAvatar] when url is null/blank or image fails to load.
 */
@Composable
fun ChatFlowAvatarWithUrl(
    avatarUrl: String?,
    label: String,
    modifier: Modifier = Modifier,
    size: Dp = 48.dp,
    status: UserPresenceStatus? = null,
) {
    val bitmap = rememberRemoteBitmap(avatarUrl)
    if (bitmap != null) {
        Box(modifier.size(size)) {
            androidx.compose.foundation.Image(
                bitmap = bitmap.asImageBitmap(),
                contentDescription = label,
                contentScale = ContentScale.Crop,
                modifier = Modifier.matchParentSize().clip(CircleShape),
            )
            if (status != null) {
                val statusColor = when (status) {
                    UserPresenceStatus.ONLINE -> ChatFlowTokens.statusOnline
                    UserPresenceStatus.BUSY -> ChatFlowTokens.statusBusy
                    UserPresenceStatus.OFFLINE -> ChatFlowTokens.statusOffline
                }
                Box(
                    Modifier
                        .align(Alignment.BottomEnd)
                        .size(size * 0.28f)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.background)
                        .padding(2.dp)
                        .background(statusColor, CircleShape)
                )
            }
        }
    } else {
        ChatFlowAvatar(label = label, modifier = modifier, size = size, status = status)
    }
}

/**
 * Full-screen image viewer dialog for attachment images.
 * Supports loading progress, pinch-to-close gesture, error state and retry.
 */
@Composable
fun FullscreenImageDialog(
    url: String,
    onDismiss: () -> Unit,
) {
    val bitmapState = rememberRemoteBitmapState(url)
    Dialog(onDismissRequest = onDismiss) {
        Box(
            Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.94f))
                .clickable { onDismiss() },
            contentAlignment = Alignment.Center,
        ) {
            IconButton(
                onClick = onDismiss,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(16.dp)
            ) {
                Icon(
                    Icons.Outlined.Close,
                    contentDescription = "Đóng",
                    tint = Color.White
                )
            }

            if (bitmapState.bitmap != null) {
                androidx.compose.foundation.Image(
                    bitmap = bitmapState.bitmap.asImageBitmap(),
                    contentDescription = "Hình ảnh đính kèm",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 16.dp, vertical = 60.dp),
                )
            } else if (bitmapState.isLoading) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    CircularProgressIndicator(
                        color = Color.White,
                        modifier = Modifier.size(36.dp),
                        strokeWidth = 3.dp
                    )
                    Text(
                        "Đang tải ảnh toàn màn hình...",
                        color = Color.White.copy(alpha = 0.85f),
                        style = MaterialTheme.typography.bodyMedium
                    )
                }
            } else {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.padding(24.dp)
                ) {
                    Icon(
                        Icons.Outlined.BrokenImage,
                        contentDescription = null,
                        tint = Color.LightGray,
                        modifier = Modifier.size(48.dp)
                    )
                    Text(
                        "Không thể tải ảnh từ máy chủ",
                        color = Color.White,
                        style = MaterialTheme.typography.bodyMedium
                    )
                    TextButton(
                        onClick = { bitmapState.onRetry() },
                        colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.primary)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(Icons.Outlined.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                            Text("Thử lại")
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun ChatFlowStatusPill(
    status: UserPresenceStatus,
    modifier: Modifier = Modifier,
) {
    val (label, color) = when (status) {
        UserPresenceStatus.ONLINE -> "Trực tuyến" to ChatFlowTokens.statusOnline
        UserPresenceStatus.BUSY -> "Bận" to ChatFlowTokens.statusBusy
        UserPresenceStatus.OFFLINE -> "Ngoại tuyến" to ChatFlowTokens.statusOffline
    }
    Row(
        modifier = modifier
            .background(color.copy(alpha = 0.15f), RoundedCornerShape(ChatFlowTokens.radiusPill))
            .border(1.dp, color.copy(alpha = 0.35f), RoundedCornerShape(ChatFlowTokens.radiusPill))
            .padding(horizontal = 8.dp, vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        Box(Modifier.size(7.dp).background(color, CircleShape))
        Text(label, style = MaterialTheme.typography.labelSmall, color = color, fontWeight = FontWeight.Medium)
    }
}

@Composable
fun ChatFlowMessageBubble(
    text: String,
    timestampMillis: Long?,
    outgoing: Boolean,
    continuesGroup: Boolean = false,
    deliveryStatus: MessageDeliveryStatus = MessageDeliveryStatus.SENT,
    isEdited: Boolean = false,
    isRecalled: Boolean = false,
    fileName: String? = null,
    attachmentUrl: String? = null,
    replyToText: String? = null,
    isPinned: Boolean = false,
    senderName: String? = null,
    attachmentType: String? = null,
    attachmentSize: Long? = null,
    onLongPress: (() -> Unit)? = null,
    onAttachmentClick: ((String, String?) -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val bubbleShape = RoundedCornerShape(
        topStart = 18.dp,
        topEnd = 18.dp,
        bottomStart = if (!outgoing && continuesGroup) 4.dp else 18.dp,
        bottomEnd = if (outgoing && continuesGroup) 4.dp else 18.dp,
    )

    val bgColor = if (isRecalled) {
        MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f)
    } else if (outgoing) {
        ChatFlowTokens.bubbleOutgoing
    } else {
        ChatFlowTokens.bubbleIncoming
    }

    val textColor = if (isRecalled) {
        MaterialTheme.colorScheme.onSurfaceVariant
    } else if (outgoing) {
        ChatFlowTokens.bubbleOutgoingText
    } else {
        ChatFlowTokens.bubbleIncomingText
    }

    Surface(
        modifier = modifier
            .widthIn(max = 310.dp)
            .pointerInput(Unit) {
                if (onLongPress != null) {
                    detectTapGestures(onLongPress = { onLongPress() })
                }
            },
        shape = bubbleShape,
        color = bgColor,
        contentColor = textColor,
        shadowElevation = if (outgoing) 1.dp else 0.dp,
    ) {
        Column(Modifier.padding(horizontal = 14.dp, vertical = 9.dp)) {
            // Optional Sender Name for group messages
            if (!outgoing && !isRecalled && !senderName.isNullOrBlank()) {
                Text(
                    text = senderName,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(bottom = 3.dp),
                )
            }

            // Optional Reply Preview
            if (!replyToText.isNullOrBlank() && !isRecalled) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 6.dp)
                        .background(
                            color = if (outgoing) Color.Black.copy(alpha = 0.25f) else MaterialTheme.colorScheme.background.copy(alpha = 0.5f),
                            shape = RoundedCornerShape(6.dp)
                        )
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .width(3.dp)
                            .height(18.dp)
                            .background(MaterialTheme.colorScheme.primary, RoundedCornerShape(2.dp))
                    )
                    Text(
                        replyToText,
                        style = MaterialTheme.typography.bodySmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        color = textColor.copy(alpha = 0.85f),
                    )
                }
            }

            // Optional Attachment Preview
            val effectiveFileName = fileName?.takeIf { it.isNotBlank() }
                ?: attachmentUrl?.substringAfterLast('/')?.takeIf { it.isNotBlank() }

            if (!effectiveFileName.isNullOrBlank() && !isRecalled) {
                val isImage = effectiveFileName.endsWith(".jpg", ignoreCase = true) ||
                        effectiveFileName.endsWith(".png", ignoreCase = true) ||
                        effectiveFileName.endsWith(".jpeg", ignoreCase = true) ||
                        effectiveFileName.endsWith(".webp", ignoreCase = true) ||
                        effectiveFileName.endsWith(".gif", ignoreCase = true) ||
                        (attachmentType?.startsWith("image/", ignoreCase = true) == true)

                if (isImage && !attachmentUrl.isNullOrBlank()) {
                    val bitmapState = rememberRemoteBitmapState(attachmentUrl)

                    if (bitmapState.bitmap != null) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bottom = 6.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .clickable {
                                    onAttachmentClick?.invoke(attachmentUrl, effectiveFileName)
                                }
                        ) {
                            androidx.compose.foundation.Image(
                                bitmap = bitmapState.bitmap.asImageBitmap(),
                                contentDescription = effectiveFileName,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(160.dp)
                                    .clip(RoundedCornerShape(8.dp))
                            )
                            // Zoom pill overlay
                            Surface(
                                modifier = Modifier
                                    .align(Alignment.BottomEnd)
                                    .padding(6.dp),
                                shape = CircleShape,
                                color = Color.Black.copy(alpha = 0.55f),
                            ) {
                                Icon(
                                    Icons.Outlined.ZoomIn,
                                    contentDescription = "Xem ảnh",
                                    tint = Color.White,
                                    modifier = Modifier.padding(4.dp).size(16.dp)
                                )
                            }
                        }
                    } else if (bitmapState.isLoading) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(110.dp)
                                .padding(bottom = 6.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(
                                    color = if (outgoing) Color.Black.copy(alpha = 0.2f) else MaterialTheme.colorScheme.background.copy(alpha = 0.3f)
                                )
                                .clickable {
                                    onAttachmentClick?.invoke(attachmentUrl, effectiveFileName)
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(24.dp),
                                    strokeWidth = 2.dp,
                                    color = MaterialTheme.colorScheme.primary
                                )
                                Text(
                                    "Đang tải ảnh...",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = textColor.copy(alpha = 0.7f)
                                )
                                Text(
                                    effectiveFileName,
                                    style = MaterialTheme.typography.labelSmall,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    } else {
                        // Error fallback with Retry button
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bottom = 6.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(
                                    color = if (outgoing) Color.Black.copy(alpha = 0.2f) else MaterialTheme.colorScheme.background.copy(alpha = 0.4f)
                                )
                                .clickable {
                                    onAttachmentClick?.invoke(attachmentUrl, effectiveFileName)
                                }
                                .padding(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                Icons.Outlined.BrokenImage,
                                contentDescription = null,
                                modifier = Modifier.size(24.dp),
                                tint = MaterialTheme.colorScheme.error
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    effectiveFileName,
                                    style = MaterialTheme.typography.bodySmall,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    fontWeight = FontWeight.Medium
                                )
                                Text(
                                    "Tải ảnh thất bại — nhấn để thử lại",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = textColor.copy(alpha = 0.65f),
                                    fontSize = 10.sp
                                )
                            }
                            IconButton(
                                onClick = { bitmapState.onRetry() },
                                modifier = Modifier.size(24.dp)
                            ) {
                                Icon(
                                    Icons.Outlined.Refresh,
                                    contentDescription = "Thử lại",
                                    modifier = Modifier.size(16.dp),
                                    tint = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                    }
                } else {
                    // Document / Non-Image file
                    val isPdf = effectiveFileName.endsWith(".pdf", ignoreCase = true) ||
                            (attachmentType?.contains("pdf", ignoreCase = true) == true)
                    val isDoc = effectiveFileName.endsWith(".txt", ignoreCase = true) ||
                            effectiveFileName.endsWith(".doc", ignoreCase = true) ||
                            effectiveFileName.endsWith(".docx", ignoreCase = true)

                    val fileIcon = if (isPdf) {
                        Icons.Outlined.PictureAsPdf
                    } else if (isDoc) {
                        Icons.Outlined.Description
                    } else {
                        Icons.AutoMirrored.Outlined.InsertDriveFile
                    }

                    val formattedSize = attachmentSize?.takeIf { it > 0 }?.let { size ->
                        when {
                            size < 1024 -> "$size B"
                            size < 1024 * 1024 -> "${size / 1024} KB"
                            else -> String.format(Locale.US, "%.1f MB", size / (1024f * 1024f))
                        }
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 6.dp)
                            .background(
                                color = if (outgoing) Color.Black.copy(alpha = 0.2f) else MaterialTheme.colorScheme.background.copy(alpha = 0.4f),
                                shape = RoundedCornerShape(8.dp)
                            )
                            .clickable {
                                if (!attachmentUrl.isNullOrBlank() && onAttachmentClick != null) {
                                    onAttachmentClick(attachmentUrl, effectiveFileName)
                                }
                            }
                            .padding(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            fileIcon,
                            contentDescription = null,
                            modifier = Modifier.size(26.dp),
                            tint = if (isPdf) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                effectiveFileName,
                                style = MaterialTheme.typography.bodySmall,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                formattedSize ?: "Tệp đính kèm • Nhấn để tải",
                                style = MaterialTheme.typography.labelSmall,
                                color = textColor.copy(alpha = 0.7f),
                                fontSize = 10.sp
                            )
                        }
                        Icon(
                            Icons.Outlined.Download,
                            contentDescription = "Tải xuống",
                            modifier = Modifier.size(18.dp),
                            tint = textColor.copy(alpha = 0.8f)
                        )
                    }
                }
            }

            if (isRecalled) {
                Text(
                    "Tin nhắn đã được thu hồi",
                    style = MaterialTheme.typography.bodyMedium,
                    fontStyle = FontStyle.Italic,
                    color = textColor
                )
            } else if (text.isNotBlank()) {
                Text(text, style = MaterialTheme.typography.bodyLarge, color = textColor)
            }

            Row(
                modifier = Modifier
                    .align(Alignment.End)
                    .padding(top = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                if (isEdited && !isRecalled) {
                    Text(
                        "(đã sửa)",
                        style = MaterialTheme.typography.labelSmall,
                        color = textColor.copy(alpha = 0.7f),
                        fontSize = 10.sp
                    )
                }
                if (isPinned && !isRecalled) {
                    Icon(
                        Icons.Outlined.PushPin,
                        contentDescription = "Đã ghim",
                        modifier = Modifier.size(11.dp),
                        tint = textColor.copy(alpha = 0.8f)
                    )
                }
                if (timestampMillis != null) {
                    Text(
                        DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(timestampMillis)),
                        style = MaterialTheme.typography.labelSmall,
                        color = textColor.copy(alpha = 0.75f),
                        maxLines = 1,
                        fontSize = 11.sp,
                    )
                }
                if (outgoing && !isRecalled) {
                    when (deliveryStatus) {
                        MessageDeliveryStatus.SENDING -> Icon(
                            Icons.Outlined.Schedule,
                            contentDescription = "Đang gửi",
                            modifier = Modifier.size(13.dp),
                            tint = textColor.copy(alpha = 0.7f)
                        )
                        MessageDeliveryStatus.SENT -> Icon(
                            Icons.Outlined.Check,
                            contentDescription = "Đã gửi",
                            modifier = Modifier.size(13.dp),
                            tint = textColor.copy(alpha = 0.8f)
                        )
                        MessageDeliveryStatus.DELIVERED -> Icon(
                            Icons.Outlined.DoneAll,
                            contentDescription = "Đã nhận",
                            modifier = Modifier.size(14.dp),
                            tint = textColor.copy(alpha = 0.85f)
                        )
                        MessageDeliveryStatus.READ -> Icon(
                            Icons.Outlined.DoneAll,
                            contentDescription = "Đã xem",
                            modifier = Modifier.size(14.dp),
                            tint = Color(0xFF67E8F9) // Cyan / Blue read receipt
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun ChatFlowTypingIndicator(
    modifier: Modifier = Modifier,
) {
    val transition = rememberInfiniteTransition(label = "typing")
    val dot1Offset by transition.animateFloat(
        initialValue = 0f, targetValue = -6f,
        animationSpec = infiniteRepeatable(tween(400), RepeatMode.Reverse), label = "dot1"
    )
    val dot2Offset by transition.animateFloat(
        initialValue = 0f, targetValue = -6f,
        animationSpec = infiniteRepeatable(tween(400, delayMillis = 150), RepeatMode.Reverse), label = "dot2"
    )
    val dot3Offset by transition.animateFloat(
        initialValue = 0f, targetValue = -6f,
        animationSpec = infiniteRepeatable(tween(400, delayMillis = 300), RepeatMode.Reverse), label = "dot3"
    )

    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceVariant,
        contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(Modifier.offset(y = dot1Offset.dp).size(6.dp).background(MaterialTheme.colorScheme.primary, CircleShape))
            Box(Modifier.offset(y = dot2Offset.dp).size(6.dp).background(MaterialTheme.colorScheme.primary, CircleShape))
            Box(Modifier.offset(y = dot3Offset.dp).size(6.dp).background(MaterialTheme.colorScheme.primary, CircleShape))
            Spacer(Modifier.width(6.dp))
            Text("đang nhập...", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
fun ChatFlowEmptyState(
    title: String,
    description: String,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
    icon: ImageVector = Icons.Outlined.ChatBubbleOutline,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier.fillMaxWidth().padding(horizontal = 28.dp, vertical = 40.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Surface(
            shape = CircleShape,
            color = MaterialTheme.colorScheme.surfaceVariant,
            tonalElevation = 2.dp
        ) {
            Icon(
                icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(18.dp).size(32.dp),
            )
        }
        Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
        Text(description, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
        if (actionLabel != null && onAction != null) {
            Spacer(Modifier.height(4.dp))
            Button(
                onClick = onAction,
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primaryContainer, contentColor = MaterialTheme.colorScheme.onPrimaryContainer),
                shape = RoundedCornerShape(ChatFlowTokens.radiusMedium)
            ) {
                Text(actionLabel, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

@Composable
fun ChatFlowNotice(
    message: String,
    isError: Boolean,
    modifier: Modifier = Modifier,
) {
    val background = if (isError) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.surfaceVariant
    val foreground = if (isError) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.onSurface
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(ChatFlowTokens.radiusSmall),
        color = background,
        contentColor = foreground,
        border = androidx.compose.foundation.BorderStroke(1.dp, if (isError) MaterialTheme.colorScheme.error.copy(alpha = 0.5f) else MaterialTheme.colorScheme.outline.copy(alpha = 0.4f)),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                if (isError) Icons.Outlined.Info else Icons.Outlined.Info,
                contentDescription = null,
                tint = if (isError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(18.dp)
            )
            Text(message, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
        }
    }
}

@Composable
fun ChatFlowBottomBar(
    selectedTab: Int,
    onSelectTab: (Int) -> Unit,
    unreadChatsCount: Int = 0,
    pendingRequestsCount: Int = 0,
    unreadNotificationsCount: Int = 0,
) {
    val tabs = listOf(
        Triple("Đoạn chat", Icons.Outlined.ChatBubbleOutline, 0),
        Triple("Bạn bè", Icons.Outlined.Group, 1),
        Triple("Thông báo", Icons.Outlined.NotificationsNone, 2),
        Triple("Cá nhân", Icons.Outlined.PersonOutline, 3),
    )
    NavigationBar(
        containerColor = MaterialTheme.colorScheme.surface,
        tonalElevation = 6.dp,
    ) {
        tabs.forEach { (label, icon, index) ->
            val badgeCount = when (index) {
                0 -> unreadChatsCount
                1 -> pendingRequestsCount
                2 -> unreadNotificationsCount
                else -> 0
            }
            NavigationBarItem(
                selected = selectedTab == index,
                onClick = { onSelectTab(index) },
                icon = {
                    Box {
                        Icon(icon, contentDescription = label)
                        if (badgeCount > 0) {
                            Box(
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .offset(x = 6.dp, y = (-4).dp)
                                    .background(MaterialTheme.colorScheme.primary, CircleShape)
                                    .padding(horizontal = 4.dp, vertical = 1.dp)
                            ) {
                                Text(
                                    if (badgeCount > 99) "99+" else badgeCount.toString(),
                                    style = MaterialTheme.typography.labelSmall,
                                    fontSize = 9.sp,
                                    color = MaterialTheme.colorScheme.onPrimary,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }
                },
                label = { Text(label, fontSize = 11.sp, fontWeight = if (selectedTab == index) FontWeight.Bold else FontWeight.Normal) },
                colors = NavigationBarItemDefaults.colors(
                    selectedIconColor = MaterialTheme.colorScheme.primary,
                    selectedTextColor = MaterialTheme.colorScheme.primary,
                    indicatorColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.15f),
                    unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            )
        }
    }
}

@Composable
fun ChatFlowSectionHeading(
    title: String,
    supportingText: String? = null,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            supportingText?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
        if (actionLabel != null && onAction != null) {
            TextButton(onClick = onAction) {
                Text(actionLabel, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
            }
        }
    }
}

@Composable
fun ChatFlowSearchField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    onSearch: (() -> Unit)? = null,
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = modifier,
        placeholder = { Text(label, color = MaterialTheme.colorScheme.onSurfaceVariant) },
        leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant) },
        trailingIcon = if (value.isNotEmpty()) {
            {
                IconButton(onClick = { onValueChange("") }) {
                    Icon(Icons.Outlined.Close, contentDescription = "Clear search", tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        } else null,
        singleLine = true,
        shape = RoundedCornerShape(ChatFlowTokens.radiusPill),
        colors = OutlinedTextFieldDefaults.colors(
            focusedContainerColor = MaterialTheme.colorScheme.surfaceVariant,
            unfocusedContainerColor = MaterialTheme.colorScheme.surfaceVariant,
            focusedBorderColor = MaterialTheme.colorScheme.primary,
            unfocusedBorderColor = Color.Transparent,
        ),
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(onSearch = { onSearch?.invoke() }),
    )
}

@Composable
fun ChatFlowMessageContextMenu(
    isOutgoing: Boolean,
    onCopy: () -> Unit,
    onReply: (() -> Unit)? = null,
    onEdit: (() -> Unit)? = null,
    onPin: (() -> Unit)? = null,
    isPinned: Boolean = false,
    onRecall: (() -> Unit)? = null,
    onDelete: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Thao tác tin nhắn", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                if (onReply != null) {
                    Row(
                        Modifier.fillMaxWidth().clickable { onReply(); onDismiss() }.padding(vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Icon(Icons.AutoMirrored.Outlined.Reply, null, tint = MaterialTheme.colorScheme.primary)
                        Text("Trả lời", style = MaterialTheme.typography.bodyLarge)
                    }
                }
                Row(
                    Modifier.fillMaxWidth().clickable { onCopy(); onDismiss() }.padding(vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Icon(Icons.Outlined.ContentCopy, null, tint = MaterialTheme.colorScheme.onSurface)
                    Text("Sao chép văn bản", style = MaterialTheme.typography.bodyLarge)
                }
                if (onPin != null) {
                    Row(
                        Modifier.fillMaxWidth().clickable { onPin(); onDismiss() }.padding(vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Icon(Icons.Outlined.PushPin, null, tint = MaterialTheme.colorScheme.onSurface)
                        Text(if (isPinned) "Bỏ ghim tin nhắn" else "Ghim tin nhắn", style = MaterialTheme.typography.bodyLarge)
                    }
                }
                if (isOutgoing && onEdit != null) {
                    Row(
                        Modifier.fillMaxWidth().clickable { onEdit(); onDismiss() }.padding(vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Icon(Icons.Outlined.Edit, null, tint = MaterialTheme.colorScheme.primary)
                        Text("Chỉnh sửa tin nhắn", style = MaterialTheme.typography.bodyLarge)
                    }
                }
                if (isOutgoing && onRecall != null) {
                    Row(
                        Modifier.fillMaxWidth().clickable { onRecall(); onDismiss() }.padding(vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Icon(Icons.AutoMirrored.Outlined.Undo, null, tint = Color(0xFFF59E0B))
                        Text("Thu hồi tin nhắn", style = MaterialTheme.typography.bodyLarge, color = Color(0xFFF59E0B))
                    }
                }
                HorizontalDivider(Modifier.padding(vertical = 4.dp), color = MaterialTheme.colorScheme.outlineVariant)
                Row(
                    Modifier.fillMaxWidth().clickable { onDelete(); onDismiss() }.padding(vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Icon(Icons.Outlined.DeleteOutline, null, tint = MaterialTheme.colorScheme.error)
                    Text("Xóa ở phía tôi", style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.error)
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Đóng") }
        },
        containerColor = MaterialTheme.colorScheme.surface,
    )
}

@Composable
fun ChatFlowAttachmentMenu(
    onPickImage: () -> Unit,
    onPickFile: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Đính kèm tệp", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold) },
        text = {
            Row(
                modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
                horizontalArrangement = Arrangement.SpaceEvenly
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.clickable { onPickImage(); onDismiss() }.padding(8.dp)
                ) {
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.primaryContainer,
                        modifier = Modifier.size(52.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(Icons.Outlined.Image, null, tint = MaterialTheme.colorScheme.primary)
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                    Text("Hình ảnh", style = MaterialTheme.typography.bodySmall)
                }
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.clickable { onPickFile(); onDismiss() }.padding(8.dp)
                ) {
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.secondaryContainer,
                        modifier = Modifier.size(52.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(Icons.AutoMirrored.Outlined.InsertDriveFile, null, tint = MaterialTheme.colorScheme.secondary)
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                    Text("Tập tin", style = MaterialTheme.typography.bodySmall)
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Đóng") }
        },
        containerColor = MaterialTheme.colorScheme.surface,
    )
}
