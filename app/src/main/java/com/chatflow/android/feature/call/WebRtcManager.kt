package com.chatflow.android.feature.call

import android.content.Context
import android.media.AudioManager
import android.util.Log
import com.chatflow.android.BuildConfig
import com.chatflow.android.data.backend.BackendApiClient
import com.chatflow.android.data.backend.BackendSessionStore
import io.socket.client.Ack
import io.socket.client.Socket
import io.socket.emitter.Emitter
import org.json.JSONObject
import org.webrtc.PeerConnection
import org.webrtc.VideoTrack

/**
 * WebRtcManager — Socket.IO signaling + native org.webrtc peer media bridge.
 *
 * Confirmed Backend Contract:
 *   REST: GET /api/call/ice-servers -> { iceServers: [...] }
 *   EMIT: call_initiate { calleeId, callType } + Ack -> { success, callId, status | code, message }
 *   ON:   call_incoming { callId, callerId, caller: { id, username, displayName, avatarUrl }, callType, createdAt }
 *   EMIT: call_accept { callId } + Ack -> Server emits call_accepted { callId, calleeId } to caller
 *   EMIT: call_reject { callId, reason } + Ack -> Server emits call_rejected { callId, calleeId, reason } to caller
 *   EMIT: call_offer { callId, sdp: { type: "offer", sdp } }
 *   EMIT: call_answer { callId, sdp: { type: "answer", sdp } }
 *   EMIT: call_ice_candidate { callId, candidate: { candidate, sdpMid, sdpMLineIndex } }
 *   EMIT: call_end { callId } + Ack -> Server emits call_ended { callId, endedBy, reason }
 */
class WebRtcManager(
    private val context: Context,
    private val socketProvider: () -> Socket?,
) {
    private val tag = "WebRtcManager"
    private val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager

    @Volatile
    private var socket: Socket? = null

    @Volatile
    private var signalingInitialized = false

    val defaultStunServers: List<String> = listOf(
        "stun:stun.l.google.com:19302",
        "stun:stun1.l.google.com:19302",
    )

    @Volatile
    var activeCallId: String? = null
        private set

    private val signalingListeners = mutableMapOf<String, Emitter.Listener>()

    var onIncomingCall: ((callId: String, callerId: String, callerName: String?, callerAvatarUrl: String?, type: CallType) -> Unit)? = null
    var onCallAccepted: ((callId: String) -> Unit)? = null
    var onCallRejected: ((callId: String, reason: String?) -> Unit)? = null
    var onCallOffer: ((callId: String, sdp: String) -> Unit)? = null
    var onCallAnswered: ((callId: String, sdp: String) -> Unit)? = null
    var onRemoteIceCandidate: ((callId: String, candidate: String, sdpMid: String?, sdpMLineIndex: Int?) -> Unit)? = null
    var onCallEndedByPeer: ((callId: String, reason: String?) -> Unit)? = null
    var onCallTimeout: ((callId: String) -> Unit)? = null
    var onCallMissed: ((callId: String) -> Unit)? = null
    var onCallHandledElsewhere: ((callId: String) -> Unit)? = null
    var onRemoteVideoTrackChanged: ((VideoTrack?) -> Unit)? = null
    var onMediaConnected: (() -> Unit)? = null
    var onMediaFailed: ((String) -> Unit)? = null
    var onMediaRecoveryFailed: ((String) -> Unit)? = null
    var onSocketConnected: (() -> Unit)? = null
    var onIceRestartRequested: ((String) -> Unit)? = null

    val nativeClient: NativeWebRtcClient by lazy {
        NativeWebRtcClient(
            context = context.applicationContext,
            onLocalIceCandidate = { candidate, sdpMid, sdpMLineIndex ->
                val callId = activeCallId ?: return@NativeWebRtcClient
                sendIceCandidate(callId, candidate, sdpMid, sdpMLineIndex)
            },
            onLocalOfferCreated = { sdp ->
                val callId = activeCallId ?: return@NativeWebRtcClient
                sendCallOffer(callId, sdp)
            },
            onLocalAnswerCreated = { sdp ->
                val callId = activeCallId ?: return@NativeWebRtcClient
                sendCallAnswer(callId, sdp)
            },
            onRemoteVideoTrack = { track ->
                onRemoteVideoTrackChanged?.invoke(track)
            },
            onConnectionConnected = {
                onMediaConnected?.invoke()
            },
            onConnectionFailed = { err ->
                onMediaFailed?.invoke(err)
            },
            onRecoveryFailed = { err ->
                onMediaRecoveryFailed?.invoke(err)
            },
            onIceRestartNeeded = {
                activeCallId?.let(::requestIceRestart)
            },
        )
    }

    @Synchronized
    private fun activeSocket(): Socket? {
        socket?.let { return it }
        return socketProvider()?.also { sock ->
            socket = sock
        }
    }

    @Synchronized
    fun initializeSignaling() {
        val sock = activeSocket() ?: run {
            Log.w(tag, "initializeSignaling: no socket available")
            return
        }
        if (signalingInitialized) {
            if (!sock.connected()) {
                Log.d(tag, "initializeSignaling: reconnecting existing socket")
                sock.connect()
            }
            return
        }
        clearSignalingListeners(sock)
        Log.d(tag, "initializeSignaling: registering signaling listeners on socket")

        val connectListener = Emitter.Listener {
            Log.d(tag, "socket connected id=${sock.id()}")
            onSocketConnected?.invoke()
        }
        val disconnectListener = Emitter.Listener { args ->
            Log.w(tag, "socket disconnected: ${args.firstOrNull()}")
        }
        val connectErrorListener = Emitter.Listener { args ->
            Log.e(tag, "socket connect_error: ${args.firstOrNull()}")
        }

        val incomingListener = Emitter.Listener { args ->
            val payload = args.firstOrNull() as? JSONObject ?: return@Listener
            Log.d(tag, "call_incoming received: $payload")
            val callId = payload.optString("callId").takeIf(String::isNotBlank) ?: return@Listener
            val callerId = payload.optString("callerId").takeIf(String::isNotBlank) ?: return@Listener
            val callerObj = payload.optJSONObject("caller")
            val callerName = callerObj?.optString("displayName")?.takeIf(String::isNotBlank)
                ?: callerObj?.optString("username")?.takeIf(String::isNotBlank)
                ?: payload.optString("callerName").takeIf(String::isNotBlank)
            val callerAvatarUrl = callerObj?.optString("avatarUrl")?.takeIf { it.isNotBlank() && it != "null" }
            val typeStr = payload.optString("callType").ifBlank { payload.optString("type") }
            val callType = if (typeStr.equals("video", ignoreCase = true)) CallType.VIDEO else CallType.AUDIO
            activeCallId = callId
            onIncomingCall?.invoke(callId, callerId, callerName, callerAvatarUrl, callType)
        }

        val acceptedListener = Emitter.Listener { args ->
            val payload = args.firstOrNull() as? JSONObject ?: return@Listener
            Log.d(tag, "call_accepted received: $payload")
            val callId = payload.optString("callId").takeIf(String::isNotBlank) ?: return@Listener
            onCallAccepted?.invoke(callId)
        }

        val rejectedListener = Emitter.Listener { args ->
            val payload = args.firstOrNull() as? JSONObject ?: return@Listener
            Log.d(tag, "call_rejected received: $payload")
            val callId = payload.optString("callId").takeIf(String::isNotBlank) ?: return@Listener
            val reason = payload.optString("reason").takeIf(String::isNotBlank)
            onCallRejected?.invoke(callId, reason)
        }

        val offerListener = Emitter.Listener { args ->
            val payload = args.firstOrNull() as? JSONObject ?: return@Listener
            val callId = payload.optString("callId").takeIf(String::isNotBlank) ?: return@Listener
            val sdpObj = payload.optJSONObject("sdp")
            val sdp = sdpObj?.optString("sdp")?.takeIf(String::isNotBlank)
                ?: payload.optString("sdp").takeIf { it.isNotBlank() && !it.startsWith("{") }
                ?: return@Listener
            Log.d(tag, "call_offer received callId=$callId sdpLen=${sdp.length}")
            onCallOffer?.invoke(callId, sdp)
        }

        val answerListener = Emitter.Listener { args ->
            val payload = args.firstOrNull() as? JSONObject ?: return@Listener
            val callId = payload.optString("callId").takeIf(String::isNotBlank) ?: return@Listener
            val sdpObj = payload.optJSONObject("sdp")
            val sdp = sdpObj?.optString("sdp")?.takeIf(String::isNotBlank)
                ?: payload.optString("sdp").takeIf { it.isNotBlank() && !it.startsWith("{") }
                ?: return@Listener
            Log.d(tag, "call_answer received callId=$callId sdpLen=${sdp.length}")
            onCallAnswered?.invoke(callId, sdp)
        }

        val iceListener = Emitter.Listener { args ->
            val payload = args.firstOrNull() as? JSONObject ?: return@Listener
            val callId = payload.optString("callId").takeIf(String::isNotBlank) ?: return@Listener
            val candObj = payload.optJSONObject("candidate")
            val candidate = candObj?.optString("candidate")?.takeIf(String::isNotBlank)
                ?: payload.optString("candidate").takeIf { it.isNotBlank() && !it.startsWith("{") }
                ?: return@Listener
            val sdpMid = candObj?.optString("sdpMid")?.takeIf(String::isNotBlank)
                ?: payload.optString("sdpMid").takeIf(String::isNotBlank)
            val sdpMLineIndex = when {
                candObj != null && candObj.has("sdpMLineIndex") -> candObj.optInt("sdpMLineIndex")
                payload.has("sdpMLineIndex") -> payload.optInt("sdpMLineIndex")
                else -> null
            }
            Log.d(tag, "call_ice_candidate received callId=$callId")
            onRemoteIceCandidate?.invoke(callId, candidate, sdpMid, sdpMLineIndex)
        }

        val endedListener = Emitter.Listener { args ->
            val payload = args.firstOrNull() as? JSONObject ?: return@Listener
            Log.d(tag, "call_ended received: $payload")
            val callId = payload.optString("callId").takeIf(String::isNotBlank) ?: return@Listener
            val reason = payload.optString("reason").takeIf(String::isNotBlank)
            onCallEndedByPeer?.invoke(callId, reason)
        }

        val timeoutListener = Emitter.Listener { args ->
            val payload = args.firstOrNull() as? JSONObject ?: return@Listener
            Log.d(tag, "call_timeout received: $payload")
            val callId = payload.optString("callId").takeIf(String::isNotBlank) ?: return@Listener
            onCallTimeout?.invoke(callId)
        }

        val missedListener = Emitter.Listener { args ->
            val payload = args.firstOrNull() as? JSONObject ?: return@Listener
            Log.d(tag, "call_missed received: $payload")
            val callId = payload.optString("callId").takeIf(String::isNotBlank) ?: return@Listener
            onCallMissed?.invoke(callId)
        }

        val handledElsewhereListener = Emitter.Listener { args ->
            val payload = args.firstOrNull() as? JSONObject ?: return@Listener
            Log.d(tag, "call_handled_elsewhere received: $payload")
            val callId = payload.optString("callId").takeIf(String::isNotBlank) ?: return@Listener
            onCallHandledElsewhere?.invoke(callId)
        }

        val iceRestartRequestedListener = Emitter.Listener { args ->
            val payload = args.firstOrNull() as? JSONObject ?: return@Listener
            val callId = payload.optString("callId").takeIf(String::isNotBlank) ?: return@Listener
            onIceRestartRequested?.invoke(callId)
        }

        signalingListeners[Socket.EVENT_CONNECT]                         = connectListener
        signalingListeners[Socket.EVENT_DISCONNECT]                      = disconnectListener
        signalingListeners[Socket.EVENT_CONNECT_ERROR]                   = connectErrorListener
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
        signalingListeners[WebRtcSignalingEvents.ON_ICE_RESTART_REQUESTED] = iceRestartRequestedListener

        signalingListeners.forEach { (event, listener) -> sock.on(event, listener) }
        signalingInitialized = true
        if (!sock.connected()) {
            sock.connect()
        }
        Log.d(tag, "initializeSignaling: ${signalingListeners.size} listeners registered, connected=${sock.connected()}")
    }

    fun isSocketConnected(): Boolean = socket?.connected() == true

    fun sendCallInitiate(
        calleeId: String,
        callType: CallType,
        onResult: (success: Boolean, serverCallId: String?, errorCode: String?, errorMessage: String?) -> Unit,
    ): Boolean {
        val sock = activeSocket() ?: run {
            Log.w(tag, "sendCallInitiate: no socket")
            return false
        }
        if (!signalingInitialized) {
            initializeSignaling()
        } else if (!sock.connected()) {
            sock.connect()
        }
        val payload = JSONObject()
            .put("calleeId", calleeId)
            .put("callType", if (callType == CallType.VIDEO) "VIDEO" else "AUDIO")
            .put("type", if (callType == CallType.VIDEO) "video" else "audio")
        Log.d(tag, "emit call_initiate calleeId=$calleeId callType=$callType connected=${sock.connected()}")
        sock.emit(WebRtcSignalingEvents.EMIT_CALL_INITIATE, payload, Ack { ackArgs ->
            val ack = ackArgs.firstOrNull() as? JSONObject
            Log.d(tag, "call_initiate ack: $ack")
            if (ack == null) {
                onResult(false, null, "INVALID_ACK", "Không nhận được phản hồi từ máy chủ.")
                return@Ack
            }
            val success = ack.optBoolean("success", false)
            if (success) {
                val serverCallId = ack.optString("callId").takeIf(String::isNotBlank)
                activeCallId = serverCallId
                onResult(true, serverCallId, null, null)
            } else {
                val code = ack.optString("code").takeIf(String::isNotBlank)
                val msg = ack.optString("message").takeIf(String::isNotBlank) ?: "Không thể thực hiện cuộc gọi."
                onResult(false, null, code, msg)
            }
        })
        return true
    }

    fun sendCallAccept(
        callId: String,
        onResult: ((success: Boolean, errorMessage: String?) -> Unit)? = null,
    ): Boolean {
        activeCallId = callId
        val sock = activeSocket() ?: return false
        if (!sock.connected()) sock.connect()
        val payload = JSONObject().put("callId", callId)
        Log.d(tag, "emit call_accept callId=$callId")
        sock.emit(WebRtcSignalingEvents.EMIT_CALL_ACCEPT, payload, Ack { ackArgs ->
            val ack = ackArgs.firstOrNull() as? JSONObject
            Log.d(tag, "call_accept ack: $ack")
            val ok = ack?.optBoolean("success", true) ?: true
            val msg = ack?.optString("message")?.takeIf(String::isNotBlank)
            onResult?.invoke(ok, msg)
        })
        return true
    }

    fun sendCallOffer(callId: String, sdp: String): Boolean {
        activeCallId = callId
        val sock = activeSocket() ?: return false
        val payload = JSONObject()
            .put("callId", callId)
            .put("sdp", JSONObject().put("type", "offer").put("sdp", sdp))
        Log.d(tag, "emit call_offer callId=$callId sdpLen=${sdp.length}")
        sock.emit(WebRtcSignalingEvents.EMIT_CALL_OFFER, payload, Ack { ackArgs ->
            Log.d(tag, "call_offer ack: ${ackArgs.firstOrNull()}")
        })
        return true
    }

    fun sendCallAnswer(callId: String, sdp: String): Boolean {
        activeCallId = callId
        val sock = activeSocket() ?: return false
        val payload = JSONObject()
            .put("callId", callId)
            .put("sdp", JSONObject().put("type", "answer").put("sdp", sdp))
        Log.d(tag, "emit call_answer callId=$callId sdpLen=${sdp.length}")
        sock.emit(WebRtcSignalingEvents.EMIT_CALL_ANSWER, payload, Ack { ackArgs ->
            Log.d(tag, "call_answer ack: ${ackArgs.firstOrNull()}")
        })
        return true
    }

    fun sendIceCandidate(callId: String, candidate: String, sdpMid: String?, sdpMLineIndex: Int?): Boolean {
        val sock = activeSocket() ?: return false
        val candObj = JSONObject().put("candidate", candidate)
        sdpMid?.let { candObj.put("sdpMid", it) }
        sdpMLineIndex?.let { candObj.put("sdpMLineIndex", it) }
        val payload = JSONObject()
            .put("callId", callId)
            .put("candidate", candObj)
        Log.d(tag, "emit call_ice_candidate callId=$callId")
        sock.emit(WebRtcSignalingEvents.EMIT_ICE_CANDIDATE, payload, Ack { ackArgs ->
            Log.d(tag, "call_ice_candidate ack: ${ackArgs.firstOrNull()}")
        })
        return true
    }

    fun sendCallReject(callId: String, reason: String? = null): Boolean {
        val sock = activeSocket() ?: return false
        val payload = JSONObject().put("callId", callId)
        reason?.let { payload.put("reason", it) }
        Log.d(tag, "emit call_reject callId=$callId reason=$reason")
        sock.emit(WebRtcSignalingEvents.EMIT_CALL_REJECT, payload, Ack { ackArgs ->
            Log.d(tag, "call_reject ack: ${ackArgs.firstOrNull()}")
        })
        return true
    }

    fun sendCallHangup(callId: String): Boolean {
        val sock = activeSocket() ?: return false
        val payload = JSONObject().put("callId", callId)
        Log.d(tag, "emit call_end callId=$callId")
        sock.emit(WebRtcSignalingEvents.EMIT_CALL_END, payload, Ack { ackArgs ->
            Log.d(tag, "call_end ack: ${ackArgs.firstOrNull()}")
        })
        return true
    }

    fun sendCallHeartbeat(callId: String): Boolean {
        val sock = activeSocket() ?: return false
        if (!sock.connected()) return false
        sock.emit(WebRtcSignalingEvents.EMIT_CALL_HEARTBEAT, JSONObject().put("callId", callId))
        return true
    }

    fun resumeCallSession(callId: String, onResult: ((Boolean) -> Unit)? = null): Boolean {
        val sock = activeSocket() ?: return false
        if (!sock.connected()) return false
        sock.emit(WebRtcSignalingEvents.EMIT_CALL_RESUME, JSONObject().put("callId", callId), Ack { args ->
            val result = args.firstOrNull() as? JSONObject
            onResult?.invoke(result?.optBoolean("success", false) == true)
        })
        return true
    }

    private fun requestIceRestart(callId: String): Boolean {
        val sock = activeSocket() ?: return false
        if (!sock.connected()) return false
        sock.emit(WebRtcSignalingEvents.EMIT_ICE_RESTART_REQUEST, JSONObject().put("callId", callId))
        return true
    }

    fun createIceRestartOffer(): Boolean = runCatching {
        nativeClient.createIceRestartOffer()
    }.getOrDefault(false)

    fun fetchIceServers(): List<PeerConnection.IceServer> {
        val fromBackend = runCatching {
            val api = BackendApiClient(
                BuildConfig.CHATFLOW_API_BASE_URL,
                BackendSessionStore(context.applicationContext),
            )
            val json = api.get("/api/call/ice-servers")
            val arr = json.optJSONArray("iceServers") ?: return@runCatching emptyList()
            val result = mutableListOf<PeerConnection.IceServer>()
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val urlsArr = obj.optJSONArray("urls")
                val urls = if (urlsArr != null) {
                    (0 until urlsArr.length()).mapNotNull { idx -> urlsArr.optString(idx).takeIf(String::isNotBlank) }
                } else {
                    listOfNotNull(obj.optString("urls").takeIf(String::isNotBlank))
                }
                if (urls.isEmpty()) continue
                val builder = PeerConnection.IceServer.builder(urls)
                obj.optString("username").takeIf(String::isNotBlank)?.let { builder.setUsername(it) }
                obj.optString("credential").takeIf(String::isNotBlank)?.let { builder.setPassword(it) }
                result.add(builder.createIceServer())
            }
            result
        }.getOrDefault(emptyList())

        return fromBackend.ifEmpty {
            defaultStunServers.map { PeerConnection.IceServer.builder(it).createIceServer() }
        }
    }

    fun setSpeakerphoneOn(on: Boolean) {
        audioManager?.let { am ->
            am.mode = if (on) AudioManager.MODE_IN_COMMUNICATION else AudioManager.MODE_NORMAL
            @Suppress("DEPRECATION")
            am.isSpeakerphoneOn = on
        }
    }

    fun setMicrophoneMute(mute: Boolean) {
        audioManager?.let { am ->
            @Suppress("DEPRECATION")
            am.isMicrophoneMute = mute
        }
    }

    private fun clearSignalingListeners(sock: Socket) {
        signalingListeners.forEach { (event, listener) ->
            sock.off(event, listener)
        }
        signalingListeners.clear()
        signalingInitialized = false
    }

    /**
     * Resets per-call audio/PeerConnection state while keeping session-level Socket.IO listeners active.
     */
    fun resetCall() {
        runCatching { nativeClient.closeCall() }
        audioManager?.let { am ->
            am.mode = AudioManager.MODE_NORMAL
            @Suppress("DEPRECATION")
            am.isSpeakerphoneOn = false
            @Suppress("DEPRECATION")
            am.isMicrophoneMute = false
        }
        activeCallId = null
        Log.d(tag, "resetCall: per-call state cleared")
    }

    /**
     * Full teardown on logout / ViewModel cleared.
     */
    @Synchronized
    fun shutdown() {
        resetCall()
        runCatching { nativeClient.releaseFactory() }
        socket?.let { sock ->
            clearSignalingListeners(sock)
            sock.disconnect()
            sock.close()
        }
        socket = null
        Log.d(tag, "shutdown: signaling and socket closed")
    }
}
