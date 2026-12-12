package com.chatflow.android.feature.call

import android.content.Context
import android.util.Log
import org.webrtc.AudioSource
import org.webrtc.AudioTrack
import org.webrtc.Camera2Enumerator
import org.webrtc.CameraVideoCapturer
import org.webrtc.DataChannel
import org.webrtc.DefaultVideoDecoderFactory
import org.webrtc.DefaultVideoEncoderFactory
import org.webrtc.EglBase
import org.webrtc.IceCandidate
import org.webrtc.MediaConstraints
import org.webrtc.MediaStream
import org.webrtc.MediaStreamTrack
import org.webrtc.PeerConnection
import org.webrtc.PeerConnectionFactory
import org.webrtc.RtpReceiver
import org.webrtc.RtpTransceiver
import org.webrtc.SdpObserver
import org.webrtc.SessionDescription
import org.webrtc.SurfaceTextureHelper
import org.webrtc.SurfaceViewRenderer
import org.webrtc.VideoSource
import org.webrtc.VideoTrack

/**
 * Encapsulates native org.webrtc PeerConnection, local audio/video capture,
 * remote video track callbacks, and ICE candidate queuing.
 */
class NativeWebRtcClient(
    private val context: Context,
    private val onLocalIceCandidate: (candidate: String, sdpMid: String?, sdpMLineIndex: Int?) -> Unit,
    private val onLocalOfferCreated: (sdp: String) -> Unit,
    private val onLocalAnswerCreated: (sdp: String) -> Unit,
    private val onRemoteVideoTrack: (VideoTrack?) -> Unit,
    private val onConnectionConnected: () -> Unit,
    private val onConnectionFailed: (String) -> Unit,
    private val onRecoveryFailed: (String) -> Unit,
    private val onIceRestartNeeded: () -> Unit,
) {
    private val tag = "NativeWebRtcClient"

    private var eglBase: EglBase? = null
    private var factory: PeerConnectionFactory? = null
    private var peerConnection: PeerConnection? = null

    private var audioSource: AudioSource? = null
    private var localAudioTrack: AudioTrack? = null

    private var surfaceTextureHelper: SurfaceTextureHelper? = null
    private var videoCapturer: CameraVideoCapturer? = null
    private var videoSource: VideoSource? = null
    private var localVideoTrack: VideoTrack? = null
    private var remoteVideoTrack: VideoTrack? = null

    private val pendingRemoteIceCandidates = mutableListOf<IceCandidate>()
    private var hasRemoteDescription = false
    private val iceRestartPolicy = IceRestartPolicy(maxAttempts = 2)

    @Synchronized
    fun startPeerConnection(iceServers: List<PeerConnection.IceServer>, isVideo: Boolean): Boolean {
        return runCatching {
            if (peerConnection != null) {
                Log.w(tag, "startPeerConnection: already active")
                return true
            }
            ensureFactoryInitialized()
            val pcFactory = factory ?: return false

            val rtcConfig = PeerConnection.RTCConfiguration(iceServers).apply {
                sdpSemantics = PeerConnection.SdpSemantics.UNIFIED_PLAN
                continualGatheringPolicy = PeerConnection.ContinualGatheringPolicy.GATHER_CONTINUALLY
            }

            val pc = pcFactory.createPeerConnection(rtcConfig, object : PeerConnection.Observer {
                override fun onIceCandidate(candidate: IceCandidate?) {
                    candidate ?: return
                    onLocalIceCandidate(candidate.sdp, candidate.sdpMid, candidate.sdpMLineIndex)
                }

                override fun onIceConnectionChange(newState: PeerConnection.IceConnectionState?) {
                    Log.d(tag, "onIceConnectionChange: $newState")
                    when (newState) {
                        PeerConnection.IceConnectionState.CONNECTED,
                        PeerConnection.IceConnectionState.COMPLETED -> {
                            iceRestartPolicy.onConnected()
                            onConnectionConnected()
                        }
                        PeerConnection.IceConnectionState.DISCONNECTED -> {
                            // ICE can recover on its own after a short network interruption.
                            // Keep PeerConnection and media tracks alive during this state.
                            Log.w(tag, "ICE temporarily disconnected; retaining PeerConnection")
                        }
                        PeerConnection.IceConnectionState.FAILED -> {
                            if (iceRestartPolicy.canAttemptRestart()) onIceRestartNeeded()
                            else onRecoveryFailed("Kết nối WebRTC không thể phục hồi sau khi thử ICE restart.")
                        }
                        else -> Unit
                    }
                }

                override fun onTrack(transceiver: RtpTransceiver?) {
                    val track = transceiver?.receiver?.track()
                    if (track is VideoTrack) {
                        remoteVideoTrack = track
                        onRemoteVideoTrack(track)
                    }
                }

                override fun onAddStream(stream: MediaStream?) {
                    val video = stream?.videoTracks?.firstOrNull()
                    if (video != null && remoteVideoTrack == null) {
                        remoteVideoTrack = video
                        onRemoteVideoTrack(video)
                    }
                }

                override fun onSignalingChange(newState: PeerConnection.SignalingState?) {
                    Log.d(tag, "onSignalingStateChange: $newState")
                }
                override fun onIceConnectionReceivingChange(receiving: Boolean) {}
                override fun onIceGatheringChange(newState: PeerConnection.IceGatheringState?) {}
                override fun onIceCandidatesRemoved(candidates: Array<out IceCandidate>?) {}
                override fun onRemoveStream(stream: MediaStream?) {}
                override fun onDataChannel(dataChannel: DataChannel?) {}
                override fun onRenegotiationNeeded() {}
                override fun onAddTrack(receiver: RtpReceiver?, streams: Array<out MediaStream>?) {}

                override fun onConnectionChange(newState: PeerConnection.PeerConnectionState?) {
                    Log.d(tag, "onPeerConnectionStateChange: $newState")
                    if (newState == PeerConnection.PeerConnectionState.CONNECTED) {
                        iceRestartPolicy.onConnected()
                    }
                }
            }) ?: return false

            peerConnection = pc
            hasRemoteDescription = false
            pendingRemoteIceCandidates.clear()

            attachLocalAudio(pc, pcFactory)
            if (isVideo) {
                attachLocalVideo(pc, pcFactory)
            }
            true
        }.onFailure {
            Log.e(tag, "startPeerConnection failed: ${it.message}", it)
            onConnectionFailed("Không thể khởi tạo WebRTC: ${it.message}")
        }.getOrDefault(false)
    }

    fun createOffer() {
        createOffer(iceRestart = false)
    }

    @Synchronized
    fun createIceRestartOffer(): Boolean {
        val pc = peerConnection ?: return false
        if (!iceRestartPolicy.reserveRestartAttempt()) return false
        return runCatching {
            pc.restartIce()
            createOffer(iceRestart = true)
            true
        }.getOrDefault(false)
    }

    private fun createOffer(iceRestart: Boolean) {
        val pc = peerConnection ?: return
        val constraints = MediaConstraints().apply {
            mandatory.add(MediaConstraints.KeyValuePair("OfferToReceiveAudio", "true"))
            mandatory.add(MediaConstraints.KeyValuePair("OfferToReceiveVideo", if (localVideoTrack != null) "true" else "false"))
            if (iceRestart) mandatory.add(MediaConstraints.KeyValuePair("IceRestart", "true"))
        }
        pc.createOffer(object : SimpleSdpObserver() {
            override fun onCreateSuccess(desc: SessionDescription?) {
                desc ?: return
                pc.setLocalDescription(object : SimpleSdpObserver() {
                    override fun onSetSuccess() {
                        onLocalOfferCreated(desc.description)
                    }
                }, desc)
            }
        }, constraints)
    }

    fun setRemoteOfferAndCreateAnswer(sdp: String) {
        val pc = peerConnection ?: return
        hasRemoteDescription = false
        val remoteDesc = SessionDescription(SessionDescription.Type.OFFER, sdp)
        pc.setRemoteDescription(object : SimpleSdpObserver() {
            override fun onSetSuccess() {
                hasRemoteDescription = true
                flushPendingIceCandidates()
                val constraints = MediaConstraints().apply {
                    mandatory.add(MediaConstraints.KeyValuePair("OfferToReceiveAudio", "true"))
                    mandatory.add(MediaConstraints.KeyValuePair("OfferToReceiveVideo", if (localVideoTrack != null) "true" else "false"))
                }
                pc.createAnswer(object : SimpleSdpObserver() {
                    override fun onCreateSuccess(desc: SessionDescription?) {
                        desc ?: return
                        pc.setLocalDescription(object : SimpleSdpObserver() {
                            override fun onSetSuccess() {
                                onLocalAnswerCreated(desc.description)
                            }
                        }, desc)
                    }
                }, constraints)
            }
        }, remoteDesc)
    }

    fun setRemoteAnswer(sdp: String) {
        val pc = peerConnection ?: return
        hasRemoteDescription = false
        val remoteDesc = SessionDescription(SessionDescription.Type.ANSWER, sdp)
        pc.setRemoteDescription(object : SimpleSdpObserver() {
            override fun onSetSuccess() {
                hasRemoteDescription = true
                flushPendingIceCandidates()
            }
        }, remoteDesc)
    }

    @Synchronized
    fun addRemoteIceCandidate(candidate: String, sdpMid: String?, sdpMLineIndex: Int?) {
        val ice = IceCandidate(sdpMid ?: "0", sdpMLineIndex ?: 0, candidate)
        val pc = peerConnection
        if (pc != null && hasRemoteDescription) {
            pc.addIceCandidate(ice)
        } else {
            pendingRemoteIceCandidates.add(ice)
        }
    }

    fun setAudioEnabled(enabled: Boolean) {
        localAudioTrack?.setEnabled(enabled)
    }

    fun setVideoEnabled(enabled: Boolean) {
        localVideoTrack?.setEnabled(enabled)
    }

    fun switchCamera() {
        videoCapturer?.switchCamera(null)
    }

    fun eglContext(): EglBase.Context? = eglBase?.eglBaseContext

    fun localVideoTrack(): VideoTrack? = localVideoTrack

    fun remoteVideoTrack(): VideoTrack? = remoteVideoTrack

    fun bindRenderer(renderer: SurfaceViewRenderer, track: VideoTrack?, mirror: Boolean) {
        val ctx = eglBase?.eglBaseContext ?: return
        runCatching {
            renderer.init(ctx, null)
            renderer.setMirror(mirror)
            renderer.setEnableHardwareScaler(true)
            track?.addSink(renderer)
        }
    }

    fun unbindRenderer(renderer: SurfaceViewRenderer, track: VideoTrack?) {
        runCatching {
            track?.removeSink(renderer)
            renderer.release()
        }
    }

    @Synchronized
    fun closeCall() {
        pendingRemoteIceCandidates.clear()
        hasRemoteDescription = false
        runCatching { videoCapturer?.stopCapture() }
        runCatching { videoCapturer?.dispose() }
        videoCapturer = null
        runCatching { surfaceTextureHelper?.dispose() }
        surfaceTextureHelper = null
        runCatching { localVideoTrack?.dispose() }
        localVideoTrack = null
        remoteVideoTrack = null
        onRemoteVideoTrack(null)
        runCatching { videoSource?.dispose() }
        videoSource = null
        runCatching { localAudioTrack?.dispose() }
        localAudioTrack = null
        runCatching { audioSource?.dispose() }
        audioSource = null
        runCatching { peerConnection?.close() }
        runCatching { peerConnection?.dispose() }
        peerConnection = null
    }

    @Synchronized
    fun releaseFactory() {
        closeCall()
        runCatching { factory?.dispose() }
        factory = null
        runCatching { eglBase?.release() }
        eglBase = null
    }

    private fun ensureFactoryInitialized() {
        if (factory != null) return
        if (!factoryInitialized) {
            PeerConnectionFactory.initialize(
                PeerConnectionFactory.InitializationOptions.builder(context.applicationContext)
                    .setEnableInternalTracer(false)
                    .createInitializationOptions()
            )
            factoryInitialized = true
        }
        val egl = EglBase.create()
        eglBase = egl
        factory = PeerConnectionFactory.builder()
            .setVideoEncoderFactory(DefaultVideoEncoderFactory(egl.eglBaseContext, true, true))
            .setVideoDecoderFactory(DefaultVideoDecoderFactory(egl.eglBaseContext))
            .createPeerConnectionFactory()
    }

    private fun attachLocalAudio(pc: PeerConnection, pcFactory: PeerConnectionFactory) {
        val constraints = MediaConstraints()
        val source = pcFactory.createAudioSource(constraints)
        audioSource = source
        val track = pcFactory.createAudioTrack("ARDAMSa0", source)
        track.setEnabled(true)
        localAudioTrack = track
        pc.addTrack(track, listOf("ARDAMS"))
    }

    private fun attachLocalVideo(pc: PeerConnection, pcFactory: PeerConnectionFactory) {
        val enumerator = Camera2Enumerator(context)
        val frontCamera = enumerator.deviceNames.firstOrNull { enumerator.isFrontFacing(it) }
            ?: enumerator.deviceNames.firstOrNull()
            ?: return
        val capturer = enumerator.createCapturer(frontCamera, null) ?: return
        videoCapturer = capturer
        val helper = SurfaceTextureHelper.create("CaptureThread", eglBase?.eglBaseContext)
        surfaceTextureHelper = helper
        val source = pcFactory.createVideoSource(capturer.isScreencast)
        videoSource = source
        capturer.initialize(helper, context, source.capturerObserver)
        capturer.startCapture(640, 480, 24)
        val track = pcFactory.createVideoTrack("ARDAMSv0", source)
        track.setEnabled(true)
        localVideoTrack = track
        pc.addTrack(track, listOf("ARDAMS"))
    }

    private fun flushPendingIceCandidates() {
        val pc = peerConnection ?: return
        val copy = pendingRemoteIceCandidates.toList()
        pendingRemoteIceCandidates.clear()
        copy.forEach { pc.addIceCandidate(it) }
    }

    private open class SimpleSdpObserver : SdpObserver {
        override fun onCreateSuccess(desc: SessionDescription?) {}
        override fun onSetSuccess() {}
        override fun onCreateFailure(error: String?) {
            Log.e("NativeWebRtcClient", "SDP create failure: $error")
        }
        override fun onSetFailure(error: String?) {
            Log.e("NativeWebRtcClient", "SDP set failure: $error")
        }
    }

    companion object {
        @Volatile
        private var factoryInitialized = false
    }
}

internal class IceRestartPolicy(private val maxAttempts: Int) {
    private var attempts = 0

    fun canAttemptRestart(): Boolean = attempts < maxAttempts

    fun reserveRestartAttempt(): Boolean {
        if (!canAttemptRestart()) return false
        attempts += 1
        return true
    }

    fun onConnected() {
        attempts = 0
    }
}
