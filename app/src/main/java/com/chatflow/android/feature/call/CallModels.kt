package com.chatflow.android.feature.call

enum class CallType {
    AUDIO,
    VIDEO
}

enum class CallState {
    IDLE,
    OUTGOING_CALLING,
    INCOMING_RINGING,
    CONNECTING,
    IN_CALL,
    ENDED
}

enum class CallEndReason {
    NORMAL,
    REJECTED,
    BUSY,
    TIMEOUT,
    NETWORK_ERROR,
    PERMISSION_DENIED,
    BACKEND_SIGNALING_UNAVAILABLE
}

data class CallSession(
    val callId: String,
    val peerUid: String,
    val peerName: String,
    val peerAvatarUrl: String? = null,
    val callType: CallType = CallType.AUDIO,
    val state: CallState = CallState.IDLE,
    val isCaller: Boolean = false,
    val durationSeconds: Long = 0L,
    val isMuted: Boolean = false,
    val isSpeakerOn: Boolean = (callType == CallType.VIDEO),
    val isVideoEnabled: Boolean = (callType == CallType.VIDEO),
    val isFrontCamera: Boolean = true,
    val endReason: CallEndReason? = null,
    val notice: String? = null,
)

/**
 * Ubuntu Signaling Contract — confirmed event names (from Ubuntu report):
 *
 * OUTGOING CALL FLOW:
 *   1. Android emits "call_initiate"  → Server → Peer receives "call_incoming"
 *   2. Peer emits   "call_accept"     → Server → Caller receives "call_accepted"
 *      OR Peer emits "call_reject"   → Server → Caller receives "call_rejected"
 *   3. Caller emits "call_offer"  (SDP offer)  → Server → Peer
 *   4. Peer emits   "call_answer" (SDP answer) → Server → Caller
 *   5. Either emits "call_ice_candidate" (ICE)  → Server → Peer
 *   6. Either emits "call_end"   → Server → Peer receives "call_ended"
 *
 * TIMEOUT / MISSED:
 *   Server emits "call_timeout" to caller, "call_missed" to callee if no answer.
 *
 * HANDLED ELSEWHERE:
 *   Server emits "call_handled_elsewhere" if another device of the callee answered.
 */
object WebRtcSignalingEvents {
    // Client → Server (emit)
    const val EMIT_CALL_INITIATE    = "call_initiate"
    const val EMIT_CALL_ACCEPT      = "call_accept"
    const val EMIT_CALL_REJECT      = "call_reject"
    const val EMIT_CALL_OFFER       = "call_offer"
    const val EMIT_CALL_ANSWER      = "call_answer"
    const val EMIT_ICE_CANDIDATE    = "call_ice_candidate"
    const val EMIT_CALL_END         = "call_end"
    const val EMIT_CALL_HEARTBEAT   = "call_heartbeat"
    const val EMIT_CALL_RESUME      = "call_resume"
    const val EMIT_ICE_RESTART_REQUEST = "call_ice_restart_request"

    // Server → Client (listen)
    const val ON_CALL_INCOMING              = "call_incoming"
    const val ON_CALL_ACCEPTED              = "call_accepted"
    const val ON_CALL_REJECTED              = "call_rejected"
    const val ON_CALL_OFFER                 = "call_offer"
    const val ON_CALL_ANSWER                = "call_answer"
    const val ON_ICE_CANDIDATE              = "call_ice_candidate"
    const val ON_CALL_ENDED                 = "call_ended"
    const val ON_CALL_TIMEOUT               = "call_timeout"
    const val ON_CALL_MISSED                = "call_missed"
    const val ON_CALL_HANDLED_ELSEWHERE     = "call_handled_elsewhere"
    const val ON_ICE_RESTART_REQUESTED      = "call_ice_restart_requested"

    // Legacy aliases (kept for backward compat — to remove after Ubuntu contract confirmed)
    @Deprecated("Use EMIT_CALL_OFFER", ReplaceWith("EMIT_CALL_OFFER"))
    const val EVENT_CALL_OFFER   = "call_offer"
    @Deprecated("Use EMIT_CALL_ANSWER", ReplaceWith("EMIT_CALL_ANSWER"))
    const val EVENT_CALL_ANSWER  = "call_answer"
    @Deprecated("Use EMIT_ICE_CANDIDATE", ReplaceWith("EMIT_ICE_CANDIDATE"))
    const val EVENT_ICE_CANDIDATE = "call_ice_candidate"
    @Deprecated("Use EMIT_CALL_REJECT", ReplaceWith("EMIT_CALL_REJECT"))
    const val EVENT_CALL_REJECT  = "call_reject"
    @Deprecated("Use EMIT_CALL_END", ReplaceWith("EMIT_CALL_END"))
    const val EVENT_CALL_HANGUP  = "call_end"
    @Deprecated("Use EMIT_CALL_END", ReplaceWith("EMIT_CALL_END"))
    const val EVENT_CALL_END     = "call_end"
}
