package com.chatflow.android.feature.call

import io.socket.client.IO
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import java.net.URI

@RunWith(RobolectricTestRunner::class)
class CallSignalingTest {

    @Test
    fun `incoming call parses backend caller object and uppercase callType`() {
        val context = RuntimeEnvironment.getApplication()
        val socket = IO.socket(URI.create("http://localhost:39999"), IO.Options().apply { forceNew = true })
        val manager = WebRtcManager(context) { socket }

        var gotCallId: String? = null
        var gotCallerId: String? = null
        var gotName: String? = null
        var gotAvatar: String? = null
        var gotType: CallType? = null

        manager.onIncomingCall = { callId, callerId, name, avatar, type ->
            gotCallId = callId
            gotCallerId = callerId
            gotName = name
            gotAvatar = avatar
            gotType = type
        }
        manager.initializeSignaling()

        val payload = JSONObject()
            .put("callId", "server-call-123")
            .put("callerId", "user-1")
            .put("callType", "VIDEO")
            .put(
                "caller",
                JSONObject()
                    .put("id", "user-1")
                    .put("username", "test1")
                    .put("displayName", "Test One")
                    .put("avatarUrl", "/api/users/user-1/avatar/a.jpg"),
            )

        socket.listeners(WebRtcSignalingEvents.ON_CALL_INCOMING).forEach { it.call(payload) }

        assertEquals("server-call-123", gotCallId)
        assertEquals("user-1", gotCallerId)
        assertEquals("Test One", gotName)
        assertEquals("/api/users/user-1/avatar/a.jpg", gotAvatar)
        assertEquals(CallType.VIDEO, gotType)

        manager.shutdown()
    }

    @Test
    fun `resetCall preserves signaling listeners for subsequent calls`() {
        val context = RuntimeEnvironment.getApplication()
        val socket = IO.socket(URI.create("http://localhost:39999"), IO.Options().apply { forceNew = true })
        val manager = WebRtcManager(context) { socket }

        var count = 0
        manager.onIncomingCall = { _, _, _, _, _ -> count++ }
        manager.initializeSignaling()

        val payload = JSONObject()
            .put("callId", "call-1")
            .put("callerId", "user-1")
            .put("callType", "AUDIO")
        socket.listeners(WebRtcSignalingEvents.ON_CALL_INCOMING).forEach { it.call(payload) }
        assertEquals(1, count)

        manager.resetCall()

        val payload2 = JSONObject()
            .put("callId", "call-2")
            .put("callerId", "user-1")
            .put("callType", "AUDIO")
        socket.listeners(WebRtcSignalingEvents.ON_CALL_INCOMING).forEach { it.call(payload2) }
        assertEquals(2, count)

        manager.shutdown()
        assertFalse(socket.hasListeners(WebRtcSignalingEvents.ON_CALL_INCOMING))
    }

    @Test
    fun `CallViewModel handles incoming, reject, and second incoming call`() {
        val context = RuntimeEnvironment.getApplication()
        val socket = IO.socket(URI.create("http://localhost:39999"), IO.Options().apply { forceNew = true })
        val vm = CallViewModel(context) { socket }

        val incoming1 = JSONObject()
            .put("callId", "c1")
            .put("callerId", "u1")
            .put("callType", "AUDIO")
        socket.listeners(WebRtcSignalingEvents.ON_CALL_INCOMING).forEach { it.call(incoming1) }

        val s1 = vm.callSession.value
        assertNotNull(s1)
        assertEquals(CallState.INCOMING_RINGING, s1?.state)
        assertEquals("c1", s1?.callId)

        vm.rejectCall()
        assertEquals(CallState.ENDED, vm.callSession.value?.state)
        vm.dismissCallDialog()
        assertNull(vm.callSession.value)

        // Second incoming call must still work
        val incoming2 = JSONObject()
            .put("callId", "c2")
            .put("callerId", "u2")
            .put("callType", "VIDEO")
        socket.listeners(WebRtcSignalingEvents.ON_CALL_INCOMING).forEach { it.call(incoming2) }

        val s2 = vm.callSession.value
        assertNotNull(s2)
        assertEquals("c2", s2?.callId)
        assertEquals(CallType.VIDEO, s2?.callType)

        vm.stopSignaling()
        assertTrue(!socket.hasListeners(WebRtcSignalingEvents.ON_CALL_INCOMING))
    }

    @Test
    fun `CallViewModel ignores duplicate call_incoming for same callId`() {
        val context = RuntimeEnvironment.getApplication()
        val socket = IO.socket(URI.create("http://localhost:39999"), IO.Options().apply { forceNew = true })
        val vm = CallViewModel(context) { socket }

        val incoming = JSONObject()
            .put("callId", "dup-call-1")
            .put("callerId", "u1")
            .put("callType", "VIDEO")
        socket.listeners(WebRtcSignalingEvents.ON_CALL_INCOMING).forEach { it.call(incoming) }
        socket.listeners(WebRtcSignalingEvents.ON_CALL_INCOMING).forEach { it.call(incoming) }

        val session = vm.callSession.value
        assertNotNull(session)
        assertEquals(CallState.INCOMING_RINGING, session?.state)
        assertEquals("dup-call-1", session?.callId)

        vm.stopSignaling()
    }

    @Test
    fun `CallViewModel ignores call_handled_elsewhere after local accept`() {
        val context = RuntimeEnvironment.getApplication()
        val socket = IO.socket(URI.create("http://localhost:39999"), IO.Options().apply { forceNew = true })
        val vm = CallViewModel(context) { socket }

        val incoming = JSONObject()
            .put("callId", "self-accept-1")
            .put("callerId", "u1")
            .put("callType", "AUDIO")
        socket.listeners(WebRtcSignalingEvents.ON_CALL_INCOMING).forEach { it.call(incoming) }

        vm.acceptCall()
        assertEquals(CallState.CONNECTING, vm.callSession.value?.state)

        val handled = JSONObject()
            .put("callId", "self-accept-1")
            .put("action", "ACCEPTED")
        socket.listeners(WebRtcSignalingEvents.ON_CALL_HANDLED_ELSEWHERE).forEach { it.call(handled) }

        assertEquals(CallState.CONNECTING, vm.callSession.value?.state)

        vm.stopSignaling()
    }
}
