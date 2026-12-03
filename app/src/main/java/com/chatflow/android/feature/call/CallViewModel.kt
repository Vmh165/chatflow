package com.chatflow.android.feature.call

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.socket.client.Socket
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.UUID

class CallViewModel(
    context: Context,
    socketProvider: () -> Socket?,
) : ViewModel() {
    private val webRtcManager = WebRtcManager(context.applicationContext, socketProvider)

    private val _callSession = MutableStateFlow<CallSession?>(null)
    val callSession: StateFlow<CallSession?> = _callSession.asStateFlow()

    private var durationJob: Job? = null
    private var autoDismissJob: Job? = null
    private var timeoutJob: Job? = null

    init {
        webRtcManager.initializeSignaling()

        webRtcManager.onIncomingCall = { callId, callerId, callerName, type ->
            val existing = _callSession.value
            if (existing != null && existing.state != CallState.ENDED && existing.state != CallState.IDLE) {
                webRtcManager.sendCallReject(callId, "busy")
            } else {
                _callSession.value = CallSession(
                    callId = callId,
                    peerUid = callerId,
                    peerName = callerName ?: "Người gọi",
                    callType = type,
                    state = CallState.INCOMING_RINGING,
                )
                startIncomingTimeoutTimer(callId)
            }
        }

        webRtcManager.onCallAccepted = { callId ->
            val current = _callSession.value
            if (current != null && current.callId == callId) {
                transitionToInCall()
            }
        }

        webRtcManager.onCallRejected = { callId, reason ->
            val current = _callSession.value
            if (current != null && current.callId == callId) {
                val message = if (reason == "busy") "Người nhận đang bận" else "Người nhận đã từ chối cuộc gọi"
                endCallSession(CallEndReason.REJECTED, message)
            }
        }

        webRtcManager.onCallAnswered = { callId, _ ->
            val current = _callSession.value
            if (current != null && current.callId == callId) {
                transitionToInCall()
            }
        }

        webRtcManager.onCallEndedByPeer = { callId, reason ->
            val current = _callSession.value
            if (current != null && current.callId == callId) {
                endCallSession(
                    if (reason == "rejected") CallEndReason.REJECTED else CallEndReason.NORMAL,
                    notice = when (reason) {
                        "rejected" -> "Người nhận đã từ chối cuộc gọi"
                        "timeout"  -> "Cuộc gọi không được trả lời"
                        "busy"     -> "Người nhận đang bận"
                        "missed"   -> "Cuộc gọi nhỡ"
                        else       -> "Cuộc gọi đã kết thúc"
                    }
                )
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
            if (current != null && current.callId == callId) {
                endCallSession(CallEndReason.NORMAL, "Cuộc gọi đã được xử lý ở thiết bị khác")
            }
        }
    }

    fun startOutgoingCall(
        peerUid: String,
        peerName: String,
        peerAvatarUrl: String? = null,
        callType: CallType = CallType.AUDIO,
    ) {
        val callId = UUID.randomUUID().toString()
        val newSession = CallSession(
            callId = callId,
            peerUid = peerUid,
            peerName = peerName,
            peerAvatarUrl = peerAvatarUrl,
            callType = callType,
            state = CallState.OUTGOING_CALLING,
            isSpeakerOn = (callType == CallType.VIDEO),
            isVideoEnabled = (callType == CallType.VIDEO),
        )
        _callSession.value = newSession

        // Step 1: emit call_initiate → Server → callee gets call_incoming
        val sent = webRtcManager.sendCallInitiate(
            callId = callId,
            calleeId = peerUid,
            callType = callType,
        )

        if (!sent) {
            _callSession.value = newSession.copy(
                notice = "Chưa kết nối Socket tới máy chủ — không thể gọi"
            )
        }

        // Apply audio settings
        webRtcManager.setSpeakerphoneOn(newSession.isSpeakerOn)
        startOutgoingTimeoutTimer(callId)
    }

    fun acceptCall() {
        val current = _callSession.value ?: return
        if (current.state != CallState.INCOMING_RINGING) return

        _callSession.value = current.copy(state = CallState.CONNECTING)
        webRtcManager.sendCallAnswer(current.callId, current.peerUid)
        transitionToInCall()
    }

    fun rejectCall(reason: String = "rejected") {
        val current = _callSession.value ?: return
        webRtcManager.sendCallReject(current.callId, reason)
        endCallSession(CallEndReason.REJECTED, "Bạn đã từ chối cuộc gọi")
    }

    fun endCall() {
        val current = _callSession.value ?: return
        webRtcManager.sendCallHangup(current.callId)
        endCallSession(CallEndReason.NORMAL, "Cuộc gọi đã kết thúc")
    }

    fun toggleMute() {
        val current = _callSession.value ?: return
        val newMuted = !current.isMuted
        webRtcManager.setMicrophoneMute(newMuted)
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
        _callSession.value = current.copy(isVideoEnabled = newVideo)
    }

    fun switchCamera() {
        val current = _callSession.value ?: return
        _callSession.value = current.copy(isFrontCamera = !current.isFrontCamera)
    }

    private fun transitionToInCall() {
        timeoutJob?.cancel()
        timeoutJob = null
        val current = _callSession.value ?: return
        _callSession.value = current.copy(state = CallState.IN_CALL)
        startDurationTimer()
    }

    private fun startOutgoingTimeoutTimer(callId: String) {
        timeoutJob?.cancel()
        timeoutJob = viewModelScope.launch {
            delay(30000L)
            val current = _callSession.value
            if (current != null && current.callId == callId && current.state == CallState.OUTGOING_CALLING) {
                webRtcManager.sendCallHangup(callId)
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

    private fun endCallSession(reason: CallEndReason, notice: String) {
        timeoutJob?.cancel()
        timeoutJob = null
        durationJob?.cancel()
        durationJob = null
        val current = _callSession.value ?: return
        _callSession.value = current.copy(
            state = CallState.ENDED,
            endReason = reason,
            notice = notice
        )
        webRtcManager.dispose()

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
        webRtcManager.dispose()
        _callSession.value = null
    }

    override fun onCleared() {
        super.onCleared()
        webRtcManager.dispose()
        timeoutJob?.cancel()
        durationJob?.cancel()
        autoDismissJob?.cancel()
    }
}
