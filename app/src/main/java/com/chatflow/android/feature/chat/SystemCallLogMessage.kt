package com.chatflow.android.feature.chat

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.CallMissed
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.CallEnd
import androidx.compose.material.icons.filled.CallMissed
import androidx.compose.material.icons.filled.PhoneDisabled
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.chatflow.android.domain.chat.CallLog
import com.chatflow.android.domain.chat.CallLogFormatter
import com.chatflow.android.domain.chat.CallLogStatus
import com.chatflow.android.domain.chat.CallLogType
import com.chatflow.android.ui.theme.ChatFlowTokens
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun SystemCallLogMessage(
    callLog: CallLog,
    currentUserId: String,
    isGroup: Boolean,
    modifier: Modifier = Modifier,
) {
    val isMissedOrRejected = callLog.callStatus == CallLogStatus.MISSED ||
        callLog.callStatus == CallLogStatus.REJECTED

    val accentColor: Color = when (callLog.callStatus) {
        CallLogStatus.COMPLETED -> MaterialTheme.colorScheme.primary
        CallLogStatus.MISSED -> MaterialTheme.colorScheme.error
        CallLogStatus.REJECTED -> MaterialTheme.colorScheme.error.copy(alpha = 0.9f)
        CallLogStatus.CANCELLED -> ChatFlowTokens.statusOffline
        CallLogStatus.INTERRUPTED -> ChatFlowTokens.statusBusy
    }

    val containerColor: Color = if (isMissedOrRejected) {
        MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.30f)
    } else {
        MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.72f)
    }

    val borderColor: Color = if (isMissedOrRejected) {
        MaterialTheme.colorScheme.error.copy(alpha = 0.35f)
    } else {
        MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)
    }

    val icon: ImageVector = when (callLog.callStatus) {
        CallLogStatus.MISSED -> Icons.AutoMirrored.Filled.CallMissed
        CallLogStatus.REJECTED -> Icons.Default.CallEnd
        CallLogStatus.CANCELLED -> Icons.Default.PhoneDisabled
        CallLogStatus.INTERRUPTED -> Icons.Default.CallEnd
        CallLogStatus.COMPLETED -> if (callLog.callType == CallLogType.VIDEO) {
            Icons.Default.Videocam
        } else {
            Icons.Default.Call
        }
    }

    val title = remember(callLog) { CallLogFormatter.titleText(callLog) }
    val subtitle = remember(callLog, currentUserId, isGroup) {
        CallLogFormatter.subtitleText(
            callLog = callLog,
            currentUserId = currentUserId,
            isGroup = isGroup,
        )
    }
    val timeText = remember(callLog.timelineTimestampMillis) {
        formatCallTime(callLog.timelineTimestampMillis)
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp),
        contentAlignment = Alignment.Center,
    ) {
        Surface(
            shape = RoundedCornerShape(ChatFlowTokens.radiusMedium),
            color = containerColor,
            border = BorderStroke(1.dp, borderColor),
            tonalElevation = 1.dp,
            modifier = Modifier.widthIn(min = 200.dp, max = 300.dp),
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Start,
            ) {
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(CircleShape)
                        .background(accentColor.copy(alpha = 0.16f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = title,
                        tint = accentColor,
                        modifier = Modifier.size(18.dp),
                    )
                }

                Spacer(Modifier.width(10.dp))

                Column(modifier = Modifier.weight(1f, fill = false)) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = if (callLog.callStatus == CallLogStatus.MISSED) {
                            MaterialTheme.colorScheme.onErrorContainer
                        } else {
                            MaterialTheme.colorScheme.onSurface
                        },
                    )

                    val metaLine = listOfNotNull(subtitle, timeText).joinToString(" • ")
                    if (metaLine.isNotBlank()) {
                        Text(
                            text = metaLine,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 2.dp),
                        )
                    }
                }
            }
        }
    }
}

private fun formatCallTime(epochMillis: Long): String? {
    if (epochMillis <= 0L) return null
    return SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(epochMillis))
}
