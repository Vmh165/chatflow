package com.chatflow.android.feature.call

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.CallEnd
import androidx.compose.material.icons.filled.Cameraswitch
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MicOff
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material.icons.filled.VideocamOff
import androidx.compose.material.icons.filled.VolumeDown
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.chatflow.android.ui.components.ChatFlowAvatarWithUrl
import org.webrtc.SurfaceViewRenderer
import org.webrtc.VideoTrack

@Composable
fun CallDialog(
    session: CallSession,
    onAccept: () -> Unit,
    onReject: () -> Unit,
    onEndCall: () -> Unit,
    onToggleMute: () -> Unit,
    onToggleSpeaker: () -> Unit,
    onToggleVideo: () -> Unit,
    onSwitchCamera: () -> Unit,
    onDismiss: () -> Unit,
    remoteVideoTrack: VideoTrack? = null,
    localVideoTrack: VideoTrack? = null,
    onBindRenderer: (SurfaceViewRenderer, VideoTrack?, Boolean) -> Unit = { _, _, _ -> },
    onUnbindRenderer: (SurfaceViewRenderer, VideoTrack?) -> Unit = { _, _ -> },
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, dismissOnClickOutside = false)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        colors = listOf(
                            Color(0xFF0F172A),
                            Color(0xFF1E293B),
                            Color(0xFF020617)
                        )
                    )
                )
        ) {
            when (session.state) {
                CallState.OUTGOING_CALLING -> {
                    OutgoingCallView(
                        session = session,
                        onCancel = onEndCall
                    )
                }
                CallState.INCOMING_RINGING -> {
                    IncomingCallView(
                        session = session,
                        onAccept = onAccept,
                        onReject = onReject
                    )
                }
                CallState.CONNECTING -> {
                    ConnectingCallView(
                        session = session,
                        onCancel = onEndCall
                    )
                }
                CallState.IN_CALL -> {
                    InCallActiveView(
                        session = session,
                        onEndCall = onEndCall,
                        onToggleMute = onToggleMute,
                        onToggleSpeaker = onToggleSpeaker,
                        onToggleVideo = onToggleVideo,
                        onSwitchCamera = onSwitchCamera,
                        remoteVideoTrack = remoteVideoTrack,
                        localVideoTrack = localVideoTrack,
                        onBindRenderer = onBindRenderer,
                        onUnbindRenderer = onUnbindRenderer,
                    )
                }
                CallState.ENDED -> {
                    CallEndedView(
                        session = session,
                        onDismiss = onDismiss
                    )
                }
                CallState.IDLE -> {}
            }
        }
    }
}

@Composable
private fun OutgoingCallView(
    session: CallSession,
    onCancel: () -> Unit,
) {
    val infiniteTransition = rememberInfiniteTransition(label = "pulse")
    val pulseScale by infiniteTransition.animateFloat(
        initialValue = 1f,
        targetValue = 1.15f,
        animationSpec = infiniteRepeatable(
            animation = tween(1000),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulseScale"
    )

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        Spacer(Modifier.height(40.dp))

        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier.size(160.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(150.dp)
                        .scale(pulseScale)
                        .background(
                            MaterialTheme.colorScheme.primary.copy(alpha = 0.2f),
                            CircleShape
                        )
                )
                ChatFlowAvatarWithUrl(
                    avatarUrl = session.peerAvatarUrl,
                    label = session.peerName,
                    size = 120.dp
                )
            }

            Spacer(Modifier.height(24.dp))
            Text(
                session.peerName,
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold,
                color = Color.White
            )
            Spacer(Modifier.height(8.dp))
            Text(
                if (session.callType == CallType.VIDEO) "Đang gọi video..." else "Đang gọi thoại...",
                style = MaterialTheme.typography.bodyLarge,
                color = Color.White.copy(alpha = 0.75f)
            )

            session.notice?.let { notice ->
                Spacer(Modifier.height(16.dp))
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = Color.Black.copy(alpha = 0.4f),
                    modifier = Modifier.padding(horizontal = 16.dp)
                ) {
                    Text(
                        notice,
                        style = MaterialTheme.typography.bodySmall,
                        color = Color(0xFFFCD34D),
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                    )
                }
            }
        }

        IconButton(
            onClick = onCancel,
            modifier = Modifier
                .size(72.dp)
                .background(Color(0xFFEF4444), CircleShape)
        ) {
            Icon(
                Icons.Default.CallEnd,
                contentDescription = "Kết thúc",
                tint = Color.White,
                modifier = Modifier.size(32.dp)
            )
        }
    }
}

@Composable
private fun IncomingCallView(
    session: CallSession,
    onAccept: () -> Unit,
    onReject: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        Spacer(Modifier.height(40.dp))

        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            ChatFlowAvatarWithUrl(
                avatarUrl = session.peerAvatarUrl,
                label = session.peerName,
                size = 120.dp
            )
            Spacer(Modifier.height(24.dp))
            Text(
                session.peerName,
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold,
                color = Color.White
            )
            Spacer(Modifier.height(8.dp))
            Text(
                if (session.callType == CallType.VIDEO) "Cuộc gọi video đến" else "Cuộc gọi thoại đến",
                style = MaterialTheme.typography.bodyLarge,
                color = Color.White.copy(alpha = 0.75f)
            )
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 32.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                IconButton(
                    onClick = onReject,
                    modifier = Modifier
                        .size(70.dp)
                        .background(Color(0xFFEF4444), CircleShape)
                ) {
                    Icon(
                        Icons.Default.CallEnd,
                        contentDescription = "Từ chối",
                        tint = Color.White,
                        modifier = Modifier.size(32.dp)
                    )
                }
                Spacer(Modifier.height(8.dp))
                Text("Từ chối", color = Color.White, style = MaterialTheme.typography.bodyMedium)
            }

            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                IconButton(
                    onClick = onAccept,
                    modifier = Modifier
                        .size(70.dp)
                        .background(Color(0xFF10B981), CircleShape)
                ) {
                    Icon(
                        if (session.callType == CallType.VIDEO) Icons.Default.Videocam else Icons.Default.Call,
                        contentDescription = "Trả lời",
                        tint = Color.White,
                        modifier = Modifier.size(32.dp)
                    )
                }
                Spacer(Modifier.height(8.dp))
                Text("Trả lời", color = Color.White, style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}

@Composable
private fun ConnectingCallView(
    session: CallSession,
    onCancel: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        Spacer(Modifier.height(40.dp))

        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            ChatFlowAvatarWithUrl(
                avatarUrl = session.peerAvatarUrl,
                label = session.peerName,
                size = 110.dp
            )
            Spacer(Modifier.height(24.dp))
            Text(
                session.peerName,
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold,
                color = Color.White
            )
            Spacer(Modifier.height(16.dp))
            CircularProgressIndicator(color = MaterialTheme.colorScheme.primary, strokeWidth = 3.dp)
            Spacer(Modifier.height(12.dp))
            Text(
                "Đang thiết lập kết nối...",
                style = MaterialTheme.typography.bodyMedium,
                color = Color.White.copy(alpha = 0.8f)
            )
        }

        IconButton(
            onClick = onCancel,
            modifier = Modifier
                .size(70.dp)
                .background(Color(0xFFEF4444), CircleShape)
        ) {
            Icon(
                Icons.Default.CallEnd,
                contentDescription = "Hủy",
                tint = Color.White,
                modifier = Modifier.size(32.dp)
            )
        }
    }
}

@Composable
private fun InCallActiveView(
    session: CallSession,
    onEndCall: () -> Unit,
    onToggleMute: () -> Unit,
    onToggleSpeaker: () -> Unit,
    onToggleVideo: () -> Unit,
    onSwitchCamera: () -> Unit,
    remoteVideoTrack: VideoTrack? = null,
    localVideoTrack: VideoTrack? = null,
    onBindRenderer: (SurfaceViewRenderer, VideoTrack?, Boolean) -> Unit = { _, _, _ -> },
    onUnbindRenderer: (SurfaceViewRenderer, VideoTrack?) -> Unit = { _, _ -> },
) {
    val durationText = String.format(
        "%02d:%02d",
        session.durationSeconds / 60,
        session.durationSeconds % 60
    )

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        // Top info bar
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.padding(top = 24.dp)
        ) {
            Text(
                session.peerName,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = Color.White
            )
            Spacer(Modifier.height(4.dp))
            Text(
                durationText,
                style = MaterialTheme.typography.bodyLarge,
                color = Color(0xFF10B981),
                fontWeight = FontWeight.SemiBold
            )
        }

        // Center visual representation (Audio avatar vs Video preview)
        if (session.callType == CallType.VIDEO) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .padding(vertical = 16.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(Color.Black.copy(alpha = 0.5f))
                    .border(1.dp, Color.White.copy(alpha = 0.2f), RoundedCornerShape(16.dp)),
                contentAlignment = Alignment.Center
            ) {
                if (remoteVideoTrack != null) {
                    AndroidView(
                        factory = { ctx ->
                            SurfaceViewRenderer(ctx).also { renderer ->
                                onBindRenderer(renderer, remoteVideoTrack, false)
                            }
                        },
                        onRelease = { renderer ->
                            onUnbindRenderer(renderer, remoteVideoTrack)
                        },
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        ChatFlowAvatarWithUrl(
                            avatarUrl = session.peerAvatarUrl,
                            label = session.peerName,
                            size = 90.dp
                        )
                        Spacer(Modifier.height(12.dp))
                        Text(
                            if (session.isVideoEnabled) "Đang chờ luồng video đối phương..." else "Camera đang tắt",
                            style = MaterialTheme.typography.bodyMedium,
                            color = Color.White.copy(alpha = 0.7f)
                        )
                    }
                }

                if (localVideoTrack != null && session.isVideoEnabled) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(12.dp)
                            .size(width = 104.dp, height = 148.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .border(1.dp, Color.White.copy(alpha = 0.5f), RoundedCornerShape(12.dp))
                    ) {
                        AndroidView(
                            factory = { ctx ->
                                SurfaceViewRenderer(ctx).apply {
                                    setZOrderMediaOverlay(true)
                                    onBindRenderer(this, localVideoTrack, session.isFrontCamera)
                                }
                            },
                            onRelease = { renderer ->
                                onUnbindRenderer(renderer, localVideoTrack)
                            },
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                }
            }
        } else {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.Center
            ) {
                ChatFlowAvatarWithUrl(
                    avatarUrl = session.peerAvatarUrl,
                    label = session.peerName,
                    size = 140.dp
                )
            }
        }

        // Bottom control action bar
        Surface(
            shape = RoundedCornerShape(28.dp),
            color = Color.Black.copy(alpha = 0.65f),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically
            ) {
                CallControlButton(
                    icon = if (session.isMuted) Icons.Default.MicOff else Icons.Default.Mic,
                    isActive = session.isMuted,
                    onClick = onToggleMute,
                    label = if (session.isMuted) "Bật mic" else "Tắt mic"
                )

                CallControlButton(
                    icon = if (session.isSpeakerOn) Icons.Default.VolumeUp else Icons.Default.VolumeDown,
                    isActive = session.isSpeakerOn,
                    onClick = onToggleSpeaker,
                    label = if (session.isSpeakerOn) "Loa ngoài" else "Loa trong"
                )

                if (session.callType == CallType.VIDEO) {
                    CallControlButton(
                        icon = if (session.isVideoEnabled) Icons.Default.Videocam else Icons.Default.VideocamOff,
                        isActive = !session.isVideoEnabled,
                        onClick = onToggleVideo,
                        label = if (session.isVideoEnabled) "Tắt cam" else "Bật cam"
                    )

                    CallControlButton(
                        icon = Icons.Default.Cameraswitch,
                        isActive = false,
                        onClick = onSwitchCamera,
                        label = "Đổi cam"
                    )
                }

                IconButton(
                    onClick = onEndCall,
                    modifier = Modifier
                        .size(56.dp)
                        .background(Color(0xFFEF4444), CircleShape)
                ) {
                    Icon(
                        Icons.Default.CallEnd,
                        contentDescription = "Kết thúc",
                        tint = Color.White,
                        modifier = Modifier.size(28.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun CallEndedView(
    session: CallSession,
    onDismiss: () -> Unit,
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .clickable { onDismiss() }
            .padding(24.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Icon(
                Icons.Default.CallEnd,
                contentDescription = null,
                tint = Color(0xFFEF4444),
                modifier = Modifier.size(56.dp)
            )
            Text(
                session.notice ?: "Cuộc gọi đã kết thúc",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = Color.White
            )
            if (session.durationSeconds > 0) {
                Text(
                    "Thời lượng: %02d:%02d".format(session.durationSeconds / 60, session.durationSeconds % 60),
                    style = MaterialTheme.typography.bodyMedium,
                    color = Color.White.copy(alpha = 0.7f)
                )
            }
        }
    }
}

@Composable
private fun CallControlButton(
    icon: ImageVector,
    isActive: Boolean,
    onClick: () -> Unit,
    label: String,
) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        IconButton(
            onClick = onClick,
            modifier = Modifier
                .size(50.dp)
                .background(
                    if (isActive) MaterialTheme.colorScheme.primary else Color.White.copy(alpha = 0.15f),
                    CircleShape
                )
        ) {
            Icon(
                icon,
                contentDescription = label,
                tint = Color.White,
                modifier = Modifier.size(24.dp)
            )
        }
        Spacer(Modifier.height(4.dp))
        Text(
            label,
            style = MaterialTheme.typography.labelSmall,
            color = Color.White.copy(alpha = 0.75f),
            fontSize = 10.sp
        )
    }
}
