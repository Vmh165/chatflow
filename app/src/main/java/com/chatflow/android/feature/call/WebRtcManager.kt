package com.chatflow.android.feature.call

import android.content.Context
import android.media.AudioManager
import android.util.Log
import io.socket.client.Socket
import io.socket.emitter.Emitter
import org.json.JSONObject

/**
 * WebRtcManager — Socket.IO signaling layer for Call/Video.
 *
 * Ubuntu contract (confirmed):
 *   EMIT: call_initiate → Server → Peer gets "call_incoming"
 *   EMIT: call_accept   → Server → Caller gets "call_accepted"
 *   EMIT: call_reject   → Server → Caller gets "call_rejected"
 *   EMIT: call_offer    (SDP offer)
 *   EMIT: call_answer   (SDP answer)
 *   EMIT: call_ice_candidate
 *   EMIT: call_end      → Server → Peer gets "call_ended"
 *
 * Native PeerConnection is NOT yet wired (requires io.github.webrtc-sdk:android).
 * Add after Ubuntu confirms TURN credentials.
 */
class WebRtcManager(
    private val context: Context,
    private val socketProvider: () -> Socket?,
) {
    private val TAG = "WebRtcManager"
    private val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager

    // STUN servers for direct peer-to-peer
    val stunServers: List<String> = listOf(
        "stun:stun.l.google.com:19302",
        "stun:stun1.l.google.com:19302",
    )

    // TURN configuration — placeholder until Ubuntu publishes credentials
    // NOTE: Calls between symmetric NAT / mobile networks will fail without TURN.
    var turnServers: List<String> = emptyList()

    private var activeCallId: String? = null
    private var signalingListeners = mutableMapOf<String, Emitter.Listener>()

    var onIncomingCall: ((callId: String, callerId: String, callerName: String?, type: CallType) -> Unit)? = null
    var onCallAnswered: ((callId: String, sdp: String) -> Unit)? = null
    var onCallAccepted: ((callId: String) -> Unit)? = null
    var onCallRejected: ((callId: String, reason: String?) -> Unit)? = null
    var onRemoteIceCandidate: ((callId: String, candidate: String, sdpMid: String?, sdpMLineIndex: Int?) -> Unit)? = null
    var onCallEndedByPeer: ((callId: String, reason: String?) -> Unit)? = null
    var onCallTimeout: ((callId: String) -> Unit)? = null
    var onCallMissed: ((callId: String) -> Unit)? = null
    var onCallHandledElsewhere: ((callId: String) -> Unit)? = null

    fun initializeSignaling() {
        val socket = socketProvider() ?: run {
            Log.w(TAG, "initializeSignaling: no socket available")
            return
        }
        clearSignalingListeners(socket)
        Log.d(TAG, "initializeSignaling: registering signaling listeners")

        // Incoming call (callee receives)
        val incomingListener = Emitter.Listener { args ->
            val payload = args.firstOrNull() as? JSONObject ?: return@Listener
            Log.d(TAG, "call_incoming received: $payload")
            val callId   = payload.optString("callId").takeIf(String::isNotBlank) ?: return@Listener
            val callerId = payload.optString("callerId").takeIf(String::isNotBlank) ?: return@Listener
            val callerName = payload.optString("callerName").takeIf(String::isNotBlank)
            val typeStr  = payload.optString("type")
            val callType = if (typeStr.equals("video", ignoreCase = true)) CallType.VIDEO else CallType.AUDIO
            onIncomingCall?.invoke(callId, callerId, callerName, callType)
        }

        // Caller receives "call_accepted" after callee calls call_accept
        val acceptedListener = Emitter.Listener { args ->
            val payload = args.firstOrNull() as? JSONObject ?: return@Listener
            Log.d(TAG, "call_accepted received: $payload")
            val callId = payload.optString("callId").takeIf(String::isNotBlank) ?: return@Listener
            onCallAccepted?.invoke(callId)
        }

        // Caller receives "call_rejected"
        val rejectedListener = Emitter.Listener { args ->
            val payload = args.firstOrNull() as? JSONObject ?: return@Listener
            Log.d(TAG, "call_rejected received: $payload")
            val callId = payload.optString("callId").takeIf(String::isNotBlank) ?: return@Listener
            val reason = payload.optString("reason").takeIf(String::isNotBlank)
            onCallRejected?.invoke(callId, reason)
            onCallEndedByPeer?.invoke(callId, reason ?: "rejected")
        }

        // SDP offer received (callee side)
        val offerListener = Emitter.Listener { args ->
            val payload = args.firstOrNull() as? JSONObject ?: return@Listener
            Log.d(TAG, "call_offer received")
            // Native PeerConnection.setRemoteDescription() goes here when WebRTC lib added
        }

        // SDP answer received (caller side)
        val answerListener = Emitter.Listener { args ->
            val payload = args.firstOrNull() as? JSONObject ?: return@Listener
            Log.d(TAG, "call_answer received")
            val callId = payload.optString("callId").takeIf(String::isNotBlank) ?: return@Listener
            val sdp    = payload.optString("sdp").orEmpty()
            onCallAnswered?.invoke(callId, sdp)
        }

        // ICE candidate (bidirectional)
        val iceListener = Emitter.Listener { args ->
            val payload = args.firstOrNull() as? JSONObject ?: return@Listener
            val callId    = payload.optString("callId").takeIf(String::isNotBlank) ?: return@Listener
            val candidate = payload.optString("candidate").takeIf(String::isNotBlank) ?: return@Listener
            val sdpMid    = payload.optString("sdpMid").takeIf(String::isNotBlank)
            val sdpMLineIndex = if (payload.has("sdpMLineIndex")) payload.optInt("sdpMLineIndex") else null
            Log.d(TAG, "call_ice_candidate received for callId=$callId")
            onRemoteIceCandidate?.invoke(callId, candidate, sdpMid, sdpMLineIndex)
        }

        // Call ended by peer
        val endedListener = Emitter.Listener { args ->
            val payload = args.firstOrNull() as? JSONObject ?: return@Listener
            Log.d(TAG, "call_ended received: $payload")
            val callId = payload.optString("callId").takeIf(String::isNotBlank) ?: return@Listener
            val reason = payload.optString("reason").takeIf(String::isNotBlank)
            onCallEndedByPeer?.invoke(callId, reason)
        }

        // Timeout (server emits if no answer)
        val timeoutListener = Emitter.Listener { args ->
            val payload = args.firstOrNull() as? JSONObject ?: return@Listener
            Log.d(TAG, "call_timeout received: $payload")
            val callId = payload.optString("callId").takeIf(String::isNotBlank) ?: return@Listener
            onCallTimeout?.invoke(callId)
            onCallEndedByPeer?.invoke(callId, "timeout")
        }

        // Missed call (server emits to callee when call was missed)
        val missedListener = Emitter.Listener { args ->
            val payload = args.firstOrNull() as? JSONObject ?: return@Listener
            Log.d(TAG, "call_missed received: $payload")
            val callId = payload.optString("callId").takeIf(String::isNotBlank) ?: return@Listener
            onCallMissed?.invoke(callId)
            onCallEndedByPeer?.invoke(callId, "missed")
        }

        // Handled elsewhere (another device answered)
        val handledElsewhereListener = Emitter.Listener { args ->
            val payload = args.firstOrNull() as? JSONObject ?: return@Listener
            Log.d(TAG, "call_handled_elsewhere received: $payload")
            val callId = payload.optString("callId").takeIf(String::isNotBlank) ?: return@Listener
            onCallHandledElsewhere?.invoke(callId)
            onCallEndedByPeer?.invoke(callId, "handled_elsewhere")
        }

        signalingListeners[WebRtcSignalingEvents.ON_CALL_INCOMING]          = incomingListener
        signalingListeners[WebRtcSignalingEvents.ON_CALL_ACCEPTED]          = acceptedListener
        signalingListeners[WebRtcSignalingEvents.ON_CALL_REJECTED]          = rejectedListener
        signalingListeners[WebRtcSignalingEvents.ON_CALL_OFFER]             = offerListener
        signalingListeners[WebRtcSignalingEvents.ON_CALL_ANSWER]            = answerListener
        signalingListeners[WebRtcSignalingEvents.ON_ICE_CANDIDATE]          = iceListener
        signalingListeners[WebRtcSignalingEvents.ON_CALL_ENDED]             = endedListener
        signalingListeners[WebRtcSignalingEvents.ON_CALL_TIMEOUT]           = timeoutListener
        signalingListeners[WebRtcSignalingEvents.ON_CALL_MISSED]            = missedListener
        signalingListeners[WebRtcSignalingEvents.ON_CALL_HANDLED_ELSEWHERE] = handledElsewhereListener

        signalingListeners.forEach { (event, listener) -> socket.on(event, listener) }
        Log.d(TAG, "initializeSignaling: ${signalingListeners.size} listeners registered")
    }

    /**
     * Step 1: Initiate outgoing call.
     * Emits "call_initiate" → Server → callee receives "call_incoming".
     */
    fun sendCallInitiate(callId: String, calleeId: String, callType: CallType): Boolean {
        activeCallId = callId
        val socket = socketProvider() ?: run {
            Log.w(TAG, "sendCallInitiate: no socket")
            return false
        }
        val payload = JSONObject()
            .put("callId", callId)
            .put("calleeId", calleeId)
            .put("type", if (callType == CallType.VIDEO) "video" else "audio")
        Log.d(TAG, "emit call_initiate callId=$callId calleeId=$calleeId")
        socket.emit(WebRtcSignalingEvents.EMIT_CALL_INITIATE, payload)
        return true
    }

    /**
     * Step 3: Send SDP offer after callee accepted.
     * When native WebRTC added: createOffer() → setLocalDescription() → emit here.
     */
    fun sendCallOffer(callId: String, callerId: String, calleeId: String, callType: CallType, sdp: String = ""): Boolean {
        activeCallId = callId
        val socket = socketProvider() ?: return false
        val payload = JSONObject()
            .put("callId", callId)
            .put("callerId", callerId)
            .put("calleeId", calleeId)
            .put("type", if (callType == CallType.VIDEO) "video" else "audio")
            .put("sdp", sdp)
        Log.d(TAG, "emit call_offer callId=$callId")
        socket.emit(WebRtcSignalingEvents.EMIT_CALL_OFFER, payload)
        return true
    }

    fun sendCallAnswer(callId: String, calleeId: String, sdp: String = ""): Boolean {
        activeCallId = callId
        val socket = socketProvider() ?: return false
        val payload = JSONObject()
            .put("callId", callId)
            .put("calleeId", calleeId)
            .put("sdp", sdp)
        Log.d(TAG, "emit call_answer callId=$callId")
        socket.emit(WebRtcSignalingEvents.EMIT_CALL_ANSWER, payload)
        return true
    }

    fun sendCallAccept(callId: String): Boolean {
        val socket = socketProvider() ?: return false
        val payload = JSONObject().put("callId", callId)
        Log.d(TAG, "emit call_accept callId=$callId")
        socket.emit(WebRtcSignalingEvents.EMIT_CALL_ACCEPT, payload)
        return true
    }

    fun sendIceCandidate(callId: String, candidate: String, sdpMid: String?, sdpMLineIndex: Int?): Boolean {
        val socket = socketProvider() ?: return false
        val payload = JSONObject()
            .put("callId", callId)
            .put("candidate", candidate)
        sdpMid?.let { payload.put("sdpMid", it) }
        sdpMLineIndex?.let { payload.put("sdpMLineIndex", it) }
        Log.d(TAG, "emit call_ice_candidate callId=$callId")
        socket.emit(WebRtcSignalingEvents.EMIT_ICE_CANDIDATE, payload)
        return true
    }

    fun sendCallReject(callId: String, reason: String? = null): Boolean {
        val socket = socketProvider() ?: return false
        val payload = JSONObject().put("callId", callId)
        reason?.let { payload.put("reason", it) }
        Log.d(TAG, "emit call_reject callId=$callId reason=$reason")
        socket.emit(WebRtcSignalingEvents.EMIT_CALL_REJECT, payload)
        return true
    }

    fun sendCallHangup(callId: String): Boolean {
        val socket = socketProvider() ?: return false
        val payload = JSONObject().put("callId", callId)
        Log.d(TAG, "emit call_end callId=$callId")
        socket.emit(WebRtcSignalingEvents.EMIT_CALL_END, payload)
        return true
    }

    fun setSpeakerphoneOn(on: Boolean) {
        audioManager?.let { am ->
            am.mode = if (on) AudioManager.MODE_IN_COMMUNICATION else AudioManager.MODE_NORMAL
            am.isSpeakerphoneOn = on
        }
    }

    fun setMicrophoneMute(mute: Boolean) {
        audioManager?.let { am ->
            am.isMicrophoneMute = mute
        }
    }

    private fun clearSignalingListeners(socket: Socket) {
        signalingListeners.forEach { (event, listener) ->
            socket.off(event, listener)
        }
        signalingListeners.clear()
    }

    fun dispose() {
        val socket = socketProvider()
        if (socket != null) {
            clearSignalingListeners(socket)
        }
        audioManager?.let { am ->
            am.mode = AudioManager.MODE_NORMAL
            am.isSpeakerphoneOn = false
            am.isMicrophoneMute = false
        }
        activeCallId = null
        Log.d(TAG, "dispose: signaling cleared")
    }
}
