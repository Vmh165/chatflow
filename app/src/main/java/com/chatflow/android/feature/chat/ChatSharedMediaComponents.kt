package com.chatflow.android.feature.chat

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.chatflow.android.domain.chat.ChatMessage
import com.chatflow.android.ui.components.ChatFlowEmptyState
import com.chatflow.android.data.backend.rememberRemoteBitmapState
import com.chatflow.android.ui.theme.ChatFlowTokens
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

fun ChatMessage.isMediaItem(): Boolean {
    if (attachmentUrl.isNullOrBlank()) return false
    val url = attachmentUrl.lowercase()
    val name = (attachmentName ?: "").lowercase()
    val type = (attachmentType ?: "").lowercase()
    return type.startsWith("image/") || type.startsWith("video/") ||
            url.endsWith(".jpg") || url.endsWith(".jpeg") || url.endsWith(".png") ||
            url.endsWith(".webp") || url.endsWith(".gif") || url.endsWith(".mp4") ||
            name.endsWith(".jpg") || name.endsWith(".jpeg") || name.endsWith(".png") ||
            name.endsWith(".webp") || name.endsWith(".gif") || name.endsWith(".mp4")
}

fun ChatMessage.isDocItem(): Boolean {
    if (attachmentUrl.isNullOrBlank()) return false
    return !isMediaItem()
}

@Composable
fun ChatSharedMediaTab(
    mediaMessages: List<ChatMessage>,
    isLoading: Boolean,
    canLoadMore: Boolean,
    onLoadMore: () -> Unit,
    onImageClick: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (mediaMessages.isEmpty() && !isLoading) {
        Box(
            modifier = modifier
                .fillMaxSize()
                .padding(24.dp),
            contentAlignment = Alignment.Center
        ) {
            ChatFlowEmptyState(
                title = "Chưa có ảnh hoặc video",
                description = "Các hình ảnh và video được gửi trong cuộc trò chuyện này sẽ xuất hiện tại đây.",
                icon = Icons.Outlined.Image
            )
        }
        return
    }

    LazyVerticalGrid(
        columns = GridCells.Fixed(3),
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(8.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        items(mediaMessages, key = { it.id }) { msg ->
            val url = msg.attachmentUrl.orEmpty()
            val bitmapState = rememberRemoteBitmapState(url)
            Box(
                modifier = Modifier
                    .aspectRatio(1f)
                    .clip(RoundedCornerShape(8.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant)
                    .clickable { onImageClick(url) },
                contentAlignment = Alignment.Center
            ) {
                if (bitmapState.bitmap != null) {
                    androidx.compose.foundation.Image(
                        bitmap = bitmapState.bitmap.asImageBitmap(),
                        contentDescription = msg.attachmentName ?: "Ảnh đã gửi",
                        modifier = Modifier.fillMaxSize(),
                        contentScale = ContentScale.Crop
                    )
                } else if (bitmapState.isLoading) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(20.dp),
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.primary
                    )
                } else {
                    Icon(
                        Icons.Outlined.Image,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
                        modifier = Modifier.size(28.dp)
                    )
                }
            }
        }

        if (canLoadMore || isLoading) {
            item(span = { GridItemSpan(3) }) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    contentAlignment = Alignment.Center
                ) {
                    if (isLoading) {
                        CircularProgressIndicator(modifier = Modifier.size(24.dp))
                    } else {
                        OutlinedButton(
                            onClick = onLoadMore,
                            shape = RoundedCornerShape(ChatFlowTokens.radiusMedium)
                        ) {
                            Icon(Icons.Outlined.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Xem ảnh cũ hơn")
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun ChatSharedFilesTab(
    fileMessages: List<ChatMessage>,
    isLoading: Boolean,
    canLoadMore: Boolean,
    onLoadMore: () -> Unit,
    onFileClick: (ChatMessage) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (fileMessages.isEmpty() && !isLoading) {
        Box(
            modifier = modifier
                .fillMaxSize()
                .padding(24.dp),
            contentAlignment = Alignment.Center
        ) {
            ChatFlowEmptyState(
                title = "Chưa có tệp tin hoặc tài liệu",
                description = "Các tệp văn bản, tài liệu, nén được gửi trong cuộc trò chuyện này sẽ xuất hiện tại đây.",
                icon = Icons.Outlined.Description
            )
        }
        return
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        items(fileMessages, key = { it.id }) { msg ->
            SharedFileItemRow(
                message = msg,
                onClick = { onFileClick(msg) }
            )
        }

        if (canLoadMore || isLoading) {
            item {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    contentAlignment = Alignment.Center
                ) {
                    if (isLoading) {
                        CircularProgressIndicator(modifier = Modifier.size(24.dp))
                    } else {
                        OutlinedButton(
                            onClick = onLoadMore,
                            shape = RoundedCornerShape(ChatFlowTokens.radiusMedium)
                        ) {
                            Icon(Icons.Outlined.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Tải tệp cũ hơn")
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun SharedFileItemRow(
    message: ChatMessage,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val fileName = message.attachmentName?.ifBlank { null }
        ?: message.attachmentUrl?.substringAfterLast('/')?.ifBlank { null }
        ?: "Tệp tin"
    val sizeText = message.attachmentSize?.let { size ->
        when {
            size >= 1024 * 1024 -> String.format(Locale.US, "%.1f MB", size / (1024.0 * 1024.0))
            size >= 1024 -> "${size / 1024} KB"
            else -> "$size B"
        }
    } ?: "Tệp đính kèm"

    val dateText = message.createdAtEpochMillis?.let {
        SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.getDefault()).format(Date(it))
    } ?: ""

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(ChatFlowTokens.radiusMedium))
            .clickable { onClick() },
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 1.dp,
        shape = RoundedCornerShape(ChatFlowTokens.radiusMedium),
        border = androidx.compose.foundation.BorderStroke(
            1.dp,
            MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f)
        )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(MaterialTheme.colorScheme.primaryContainer),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    Icons.Outlined.Description,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.size(24.dp)
                )
            }

            Spacer(Modifier.width(12.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = fileName,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Spacer(Modifier.height(2.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = sizeText,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (dateText.isNotBlank()) {
                        Text(
                            text = " • $dateText",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            Spacer(Modifier.width(8.dp))

            Icon(
                Icons.Outlined.Download,
                contentDescription = "Tải về",
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(22.dp)
            )
        }
    }
}
