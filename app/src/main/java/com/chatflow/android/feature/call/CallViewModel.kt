package com.chatflow.android.feature.call

import android.content.Context
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import io.socket.client.Socket
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.webrtc.SurfaceViewRenderer
import org.webrtc.VideoTrack
import java.util.UUID

class CallViewModel(
    context: Context,
    socketProvider: () -> Socket?,
) : ViewModel() {
    private val tag = "CallViewModel"
    private val webRtcManager = WebRtcManager(context.applicationContext, socketProvider)

    private val _callSession = MutableStateFlow<CallSession?>(null)
    val callSession: StateFlow<CallSession?> = _callSession.asStateFlow()

    private val _remoteVideoTrack = MutableStateFlow<VideoTrack?>(null)
    val remoteVideoTrack: StateFlow<VideoTrack?> = _remoteVideoTrack.asStateFlow()

    private var durationJob: Job? = null
    private var autoDismissJob: Job? = null
    private var timeoutJob: Job? = null
    private var mediaSetupJob: Job? = null
    private var heartbeatJob: Job? = null
    private val pendingOfferQueue = mutableListOf<Pair<String, String>>()

    init {
        setupSignalingCallbacks()
        webRtcManager.initializeSignaling()
    }

    fun startSignaling() {
        webRtcManager.initializeSignaling()
    }

    fun stopSignaling() {
        cancelAllJobs()
        _callSession.value = null
        _remoteVideoTrack.value = null
        webRtcManager.shutdown()
    }

    private fun setupSignalingCallbacks() {
        webRtcManager.onIncomingCall = { callId, callerId, callerName, callerAvatarUrl, type ->
            val existing = _callSession.value
            if (existing != null && existing.callId == callId && existing.state != CallState.ENDED && existing.state != CallState.IDLE) {
                Log.d(tag, "onIncomingCall: ignoring duplicate call_incoming for callId=$callId")
            } else if (existing != null && existing.state != CallState.ENDED && existing.state != CallState.IDLE) {
                webRtcManager.sendCallReject(callId, "BUSY")
            } else {
                autoDismissJob?.cancel()
                pendingOfferQueue.clear()
                _callSession.value = CallSession(
                    callId = callId,
                    peerUid = callerId,
                    peerName = callerName ?: "Người gọi",
                    peerAvatarUrl = callerAvatarUrl,
                    callType = type,
                    state = CallState.INCOMING_RINGING,
                )
                webRtcManager.setSpeakerphoneOn(type == CallType.VIDEO)
                startIncomingTimeoutTimer(callId)
            }
        }

        webRtcManager.onCallAccepted = { callId ->
            val current = _callSession.value
            if (current != null && current.callId == callId) {
                timeoutJob?.cancel()
                timeoutJob = null
                _callSession.value = current.copy(state = CallState.CONNECTING)
                startHeartbeat(callId)
                startCallerPeerConnection(callId, current.callType == CallType.VIDEO)
            }
        }

        webRtcManager.onCallRejected = { callId, reason ->
            val current = _callSession.value
            if (current != null && current.callId == callId) {
                val isBusy = reason.equals("busy", ignoreCase = true)
                val message = if (isBusy) "Người nhận đang bận" else "Người nhận đã từ chối cuộc gọi"
                endCallSession(if (isBusy) CallEndReason.BUSY else CallEndReason.REJECTED, message)
            }
        }

        webRtcManager.onCallOffer = { callId, sdp ->
            val current = _callSession.value
            if (current != null && current.callId == callId) {
                if (mediaSetupJob?.isActive == true) {
                    synchronized(pendingOfferQueue) { pendingOfferQueue.add(callId to sdp) }
                } else {
                    handleRemoteOffer(callId, sdp, current.callType == CallType.VIDEO)
                }
            }
        }

        webRtcManager.onCallAnswered = { callId, sdp ->
            val current = _callSession.value
            if (current != null && current.callId == callId) {
                if (sdp.isNotBlank()) {
                    runCatching { webRtcManager.nativeClient.setRemoteAnswer(sdp) }
                }
                transitionToInCall()
            }
        }

        webRtcManager.onRemoteIceCandidate = { callId, candidate, sdpMid, sdpMLineIndex ->
            val current = _callSession.value
            if (current != null && current.callId == callId) {
                runCatching {
                    webRtcManager.nativeClient.addRemoteIceCandidate(candidate, sdpMid, sdpMLineIndex)
                }
            }
        }

        webRtcManager.onCallEndedByPeer = { callId, reason ->
            val current = _callSession.value
            if (current != null && current.callId == callId && current.state != CallState.ENDED) {
                val endReason = when {
                    reason.equals("rejected", ignoreCase = true) || reason.equals("declined", ignoreCase = true) -> CallEndReason.REJECTED
                    reason.equals("busy", ignoreCase = true) -> CallEndReason.BUSY
                    reason.equals("timeout", ignoreCase = true) || reason.equals("missed", ignoreCase = true) -> CallEndReason.TIMEOUT
                    else -> CallEndReason.NORMAL
                }
                val notice = when {
                    reason.equals("rejected", ignoreCase = true) || reason.equals("declined", ignoreCase = true) -> "Người nhận đã từ chối cuộc gọi"
                    reason.equals("busy", ignoreCase = true) -> "Người nhận đang bận"
                    reason.equals("timeout", ignoreCase = true) -> "Cuộc gọi không được trả lời"
                    reason.equals("missed", ignoreCase = true) -> "Cuộc gọi nhỡ"
                    reason.equals("CALLER_CANCELLED", ignoreCase = true) -> "Người gọi đã hủy cuộc gọi"
                    reason.equals("CALLER_DISCONNECTED", ignoreCase = true) -> "Người gọi đã mất kết nối"
                    reason.equals("USER_HUNG_UP", ignoreCase = true) -> "Cuộc gọi đã kết thúc"
                    else -> "Cuộc gọi đã kết thúc"
                }
                endCallSession(endReason, notice)
            }
        }

        webRtcManager.onCallTimeout = { callId ->
            val current = _callSession.value
            if (current != null && current.callId == callId) {
                endCallSession(CallEndReason.TIMEOUT, "Cuộc gọi không được trả lời")
            }
        }

        webRtcManager.onCallMissed = { callId ->
            val current = _callSession.value
            if (current != null && current.callId == callId) {
                endCallSession(CallEndReason.TIMEOUT, "Cuộc gọi nhỡ")
            }
        }

        webRtcManager.onCallHandledElsewhere = { callId ->
            val current = _callSession.value
            if (current != null && current.callId == callId && current.state == CallState.INCOMING_RINGING) {
                endCallSession(CallEndReason.NORMAL, "Cuộc gọi đã được xử lý ở thiết bị khác")
            }
        }

        webRtcManager.onRemoteVideoTrackChanged = { track ->
            _remoteVideoTrack.value = track
        }

        webRtcManager.onMediaConnected = {
            val current = _callSession.value
            if (current != null && current.state == CallState.CONNECTING) {
                transitionToInCall()
            }
        }

        webRtcManager.onMediaFailed = { err ->
            Log.e(tag, "Media error: $err")
        }

        webRtcManager.onMediaRecoveryFailed = { err ->
            Log.e(tag, "Media recovery exhausted: $err")
            val current = _callSession.value
            if (current != null && current.state != CallState.ENDED && !current.callId.startsWith("pending-")) {
                webRtcManager.sendCallHangup(current.callId)
                endCallSession(CallEndReason.NETWORK_ERROR, "Kết nối mạng không thể phục hồi")
            }
        }

        webRtcManager.onSocketConnected = {
            val current = _callSession.value
            if (current != null && current.state in setOf(CallState.CONNECTING, CallState.IN_CALL) &&
                !current.callId.startsWith("pending-")) {
                startHeartbeat(current.callId)
                webRtcManager.resumeCallSession(current.callId)
            }
        }

        webRtcManager.onIceRestartRequested = { callId ->
            val current = _callSession.value
            if (current != null && current.callId == callId && current.isCaller &&
                current.state in setOf(CallState.CONNECTING, CallState.IN_CALL)) {
                if (!webRtcManager.createIceRestartOffer()) {
                    webRtcManager.sendCallHangup(callId)
                    endCallSession(CallEndReason.NETWORK_ERROR, "Không thể khôi phục kết nối WebRTC")
                }
            }
        }
    }

    fun startOutgoingCall(
        peerUid: String,
        peerName: String,
        peerAvatarUrl: String? = null,
        callType: CallType = CallType.AUDIO,
    ) {
        val existing = _callSession.value
        if (existing != null && existing.state != CallState.ENDED && existing.state != CallState.IDLE) {
            Log.w(tag, "startOutgoingCall ignored: another call is active")
            return
        }
        if (peerUid.isBlank()) {
            Log.w(tag, "startOutgoingCall ignored: peerUid is blank")
            return
        }
        autoDismissJob?.cancel()
        pendingOfferQueue.clear()

        val tempCallId = "pending-${UUID.randomUUID()}"
        val newSession = CallSession(
            callId = tempCallId,
            peerUid = peerUid,
            peerName = peerName,
            peerAvatarUrl = peerAvatarUrl,
            callType = callType,
            state = CallState.OUTGOING_CALLING,
            isCaller = true,
            isSpeakerOn = (callType == CallType.VIDEO),
            isVideoEnabled = (callType == CallType.VIDEO),
        )
        _callSession.value = newSession
        webRtcManager.setSpeakerphoneOn(newSession.isSpeakerOn)

        val emitted = webRtcManager.sendCallInitiate(
            calleeId = peerUid,
            callType = callType,
        ) { success, serverCallId, errorCode, errorMessage ->
            val current = _callSession.value ?: return@sendCallInitiate
            if (current.callId != tempCallId) return@sendCallInitiate
            if (success && !serverCallId.isNullOrBlank()) {
                _callSession.value = current.copy(callId = serverCallId)
                startOutgoingTimeoutTimer(serverCallId)
            } else {
                val reason = when (errorCode?.uppercase()) {
                    "CALLEE_BUSY", "CALLER_BUSY" -> CallEndReason.BUSY
                    "USER_OFFLINE" -> CallEndReason.TIMEOUT
                    else -> CallEndReason.BACKEND_SIGNALING_UNAVAILABLE
                }
                endCallSession(reason, errorMessage ?: "Không thể thực hiện cuộc gọi")
            }
        }

        if (!emitted) {
            endCallSession(
                CallEndReason.BACKEND_SIGNALING_UNAVAILABLE,
                "Chưa kết nối Socket tới máy chủ — không thể gọi",
            )
            return
        }

        startOutgoingTimeoutTimer(tempCallId)
    }

    fun acceptCall() {
        val current = _callSession.value ?: return
        if (current.state != CallState.INCOMING_RINGING) return

        timeoutJob?.cancel()
        timeoutJob = null
        _callSession.value = current.copy(state = CallState.CONNECTING)

        // Start native PeerConnection before or right as we emit call_accept so we're ready for call_offer
        mediaSetupJob?.cancel()
        mediaSetupJob = viewModelScope.launch(Dispatchers.IO) {
            val iceServers = webRtcManager.fetchIceServers()
            val started = webRtcManager.nativeClient.startPeerConnection(
                iceServers = iceServers,
                isVideo = (current.callType == CallType.VIDEO),
            )
            if (started) {
                val queued = synchronized(pendingOfferQueue) {
                    val items = pendingOfferQueue.toList()
                    pendingOfferQueue.clear()
                    items
                }
                queued.firstOrNull { it.first == current.callId }?.let { (_, sdp) ->
                    webRtcManager.nativeClient.setRemoteOfferAndCreateAnswer(sdp)
                }
            }
        }

        webRtcManager.sendCallAccept(current.callId) { success, errMsg ->
            if (!success) {
                endCallSession(CallEndReason.NORMAL, errMsg ?: "Không thể chấp nhận cuộc gọi")
            } else {
                // Transition to IN_CALL even on signaling-only or before ICE completes
                val now = _callSession.value
                if (now != null && now.callId == current.callId && now.state == CallState.CONNECTING) {
                    transitionToInCall()
                }
                startHeartbeat(current.callId)
            }
        }
    }

    fun rejectCall(reason: String = "DECLINED") {
        val current = _callSession.value ?: return
        if (current.state == CallState.ENDED) return
        webRtcManager.sendCallReject(current.callId, reason)
        endCallSession(CallEndReason.REJECTED, "Bạn đã từ chối cuộc gọi")
    }

    fun endCall() {
        val current = _callSession.value ?: return
        if (current.state == CallState.ENDED) return
        if (!current.callId.startsWith("pending-")) {
            webRtcManager.sendCallHangup(current.callId)
        }
        endCallSession(CallEndReason.NORMAL, "Cuộc gọi đã kết thúc")
    }

    fun toggleMute() {
        val current = _callSession.value ?: return
        val newMuted = !current.isMuted
        webRtcManager.setMicrophoneMute(newMuted)
        runCatching { webRtcManager.nativeClient.setAudioEnabled(!newMuted) }
        _callSession.value = current.copy(isMuted = newMuted)
    }

    fun toggleSpeaker() {
        val current = _callSession.value ?: return
        val newSpeaker = !current.isSpeakerOn
        webRtcManager.setSpeakerphoneOn(newSpeaker)
        _callSession.value = current.copy(isSpeakerOn = newSpeaker)
    }

    fun toggleVideo() {
        val current = _callSession.value ?: return
        val newVideo = !current.isVideoEnabled
        runCatching { webRtcManager.nativeClient.setVideoEnabled(newVideo) }
        _callSession.value = current.copy(isVideoEnabled = newVideo)
    }

    fun switchCamera() {
        val current = _callSession.value ?: return
        runCatching { webRtcManager.nativeClient.switchCamera() }
        _callSession.value = current.copy(isFrontCamera = !current.isFrontCamera)
    }

    fun localVideoTrack(): VideoTrack? = runCatching { webRtcManager.nativeClient.localVideoTrack() }.getOrNull()

    fun bindRenderer(renderer: SurfaceViewRenderer, track: VideoTrack?, mirror: Boolean) {
        webRtcManager.nativeClient.bindRenderer(renderer, track, mirror)
    }

    fun unbindRenderer(renderer: SurfaceViewRenderer, track: VideoTrack?) {
        webRtcManager.nativeClient.unbindRenderer(renderer, track)
    }

    private fun startCallerPeerConnection(callId: String, isVideo: Boolean) {
        mediaSetupJob?.cancel()
        mediaSetupJob = viewModelScope.launch(Dispatchers.IO) {
            val iceServers = webRtcManager.fetchIceServers()
            val started = webRtcManager.nativeClient.startPeerConnection(
                iceServers = iceServers,
                isVideo = isVideo,
            )
            if (started) {
                webRtcManager.nativeClient.createOffer()
            } else {
                // Fallback to signaling-only IN_CALL if native WebRTC cannot start on this device
                val current = _callSession.value
                if (current != null && current.callId == callId && current.state == CallState.CONNECTING) {
                    transitionToInCall()
                }
            }
        }
    }

    private fun handleRemoteOffer(callId: String, sdp: String, isVideo: Boolean) {
        viewModelScope.launch(Dispatchers.IO) {
            val iceServers = webRtcManager.fetchIceServers()
            val started = webRtcManager.nativeClient.startPeerConnection(
                iceServers = iceServers,
                isVideo = isVideo,
            )
            if (started) {
                webRtcManager.nativeClient.setRemoteOfferAndCreateAnswer(sdp)
            }
            val current = _callSession.value
            if (current != null && current.callId == callId && current.state == CallState.CONNECTING) {
                transitionToInCall()
            }
        }
    }

    private fun transitionToInCall() {
        timeoutJob?.cancel()
        timeoutJob = null
        val current = _callSession.value ?: return
        if (current.state == CallState.IN_CALL) return
        _callSession.value = current.copy(state = CallState.IN_CALL)
        startDurationTimer()
    }

    private fun startOutgoingTimeoutTimer(callId: String) {
        timeoutJob?.cancel()
        timeoutJob = viewModelScope.launch {
            delay(30000L)
            val current = _callSession.value
            if (current != null && current.callId == callId && current.state == CallState.OUTGOING_CALLING) {
                if (!callId.startsWith("pending-")) {
                    webRtcManager.sendCallHangup(callId)
                }
                endCallSession(CallEndReason.TIMEOUT, "Không có phản hồi từ người nhận (30s)")
            }
        }
    }

    private fun startIncomingTimeoutTimer(callId: String) {
        timeoutJob?.cancel()
        timeoutJob = viewModelScope.launch {
            delay(35000L)
            val current = _callSession.value
            if (current != null && current.callId == callId && current.state == CallState.INCOMING_RINGING) {
                endCallSession(CallEndReason.TIMEOUT, "Cuộc gọi nhỡ")
            }
        }
    }

    private fun startDurationTimer() {
        durationJob?.cancel()
        durationJob = viewModelScope.launch {
            while (isActive) {
                delay(1000L)
                val current = _callSession.value ?: break
                if (current.state == CallState.IN_CALL) {
                    _callSession.value = current.copy(durationSeconds = current.durationSeconds + 1)
                } else {
                    break
                }
            }
        }
    }

    private fun startHeartbeat(callId: String) {
        heartbeatJob?.cancel()
        heartbeatJob = viewModelScope.launch {
            while (isActive) {
                val current = _callSession.value
                if (current == null || current.callId != callId ||
                    current.state !in setOf(CallState.CONNECTING, CallState.IN_CALL)) break
                webRtcManager.sendCallHeartbeat(callId)
                delay(10_000L)
            }
        }
    }

    private fun endCallSession(reason: CallEndReason, notice: String) {
        val current = _callSession.value ?: return
        if (current.state == CallState.ENDED) return
        timeoutJob?.cancel()
        timeoutJob = null
        durationJob?.cancel()
        durationJob = null
        mediaSetupJob?.cancel()
        mediaSetupJob = null
        heartbeatJob?.cancel()
        heartbeatJob = null
        _callSession.value = current.copy(
            state = CallState.ENDED,
            endReason = reason,
            notice = notice,
        )
        _remoteVideoTrack.value = null
        webRtcManager.resetCall()

        autoDismissJob?.cancel()
        autoDismissJob = viewModelScope.launch {
            delay(2500L)
            _callSession.value = null
        }
    }

    fun dismissCallDialog() {
        timeoutJob?.cancel()
        timeoutJob = null
        autoDismissJob?.cancel()
        durationJob?.cancel()
        mediaSetupJob?.cancel()
        _remoteVideoTrack.value = null
        webRtcManager.resetCall()
        _callSession.value = null
    }

    private fun cancelAllJobs() {
        timeoutJob?.cancel()
        durationJob?.cancel()
        autoDismissJob?.cancel()
        mediaSetupJob?.cancel()
        heartbeatJob?.cancel()
    }

    override fun onCleared() {
        super.onCleared()
        cancelAllJobs()
        _remoteVideoTrack.value = null
        webRtcManager.shutdown()
    }

    companion object {
        fun factory(context: Context, socketProvider: () -> Socket?): ViewModelProvider.Factory =
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T {
                    if (!modelClass.isAssignableFrom(CallViewModel::class.java)) {
                        throw IllegalArgumentException("Unknown ViewModel class: ${modelClass.name}")
                    }
                    return CallViewModel(context, socketProvider) as T
                }
            }
    }
}
