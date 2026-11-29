package com.cruceelmilagro.app.ui.chat

import android.content.Context
import android.view.TextureView
import android.widget.FrameLayout
import com.cruceelmilagro.app.BuildConfig
import io.agora.rtc2.IRtcEngineEventHandler
import io.agora.rtc2.RtcEngine
import io.agora.rtc2.RtcEngineConfig
import io.agora.rtc2.video.VideoCanvas

/**
 * Integración con Agora RTC — EN PAUSA (spec 013). Solo actúa si `BuildConfig.FEATURE_LLAMADAS` es true.
 *
 * - El App ID viene de `BuildConfig.AGORA_APP_ID` (local.properties `agora.appId` o variable AGORA_APP_ID).
 * - **El App Certificate no está ni debe estar en el cliente.** Cuando se reactiven las llamadas, el token se
 *   pedirá a una Cloud Function (spec 009 §4) y se pasará a [joinCall] vía [tokenProvider].
 */
class AgoraCallManager(private val context: Context) : MotorLlamadas {
    private val appId: String = BuildConfig.AGORA_APP_ID
    private var rtcEngine: RtcEngine? = null

    /** Habilitado solo con el interruptor encendido y un App ID configurado localmente. */
    private val enabled: Boolean get() = BuildConfig.FEATURE_LLAMADAS && appId.isNotBlank()

    /**
     * Proveedor del token del canal (a conectar con la Cloud Function en la spec de reactivación).
     * Por defecto devuelve vacío: Agora se une sin token, válido solo si el proyecto no exige certificado.
     */
    override var tokenProvider: (channelName: String) -> String = { "" }
    
    override var listener: MotorLlamadas.CallEventListener? = null

    private val rtcEventHandler = object : IRtcEngineEventHandler() {
        override fun onUserJoined(uid: Int, elapsed: Int) {
            listener?.onUserJoined(uid)
        }

        override fun onUserOffline(uid: Int, reason: Int) {
            listener?.onUserOffline(uid)
        }

        override fun onJoinChannelSuccess(channel: String?, uid: Int, elapsed: Int) {
            listener?.onJoinSuccess(uid)
        }

        // Razones estándar de Agora RTC 4.x:
        // 5 = REMOTE_MUTED, 6 = REMOTE_UNMUTED
        override fun onRemoteAudioStateChanged(uid: Int, state: Int, reason: Int, elapsed: Int) {
            when (reason) {
                5 -> listener?.onRemoteAudioMuted(uid, true)
                6 -> listener?.onRemoteAudioMuted(uid, false)
            }
        }

        override fun onRemoteVideoStateChanged(uid: Int, state: Int, reason: Int, elapsed: Int) {
            when (reason) {
                5 -> listener?.onRemoteVideoMuted(uid, true)
                6 -> listener?.onRemoteVideoMuted(uid, false)
            }
        }

        override fun onError(err: Int) {
            android.util.Log.e("AgoraCallManager", "Agora error code: $err")
            val handler = android.os.Handler(android.os.Looper.getMainLooper())
            handler.post {
                android.widget.Toast.makeText(context, "Error de Agora: $err (Verifica si tu proyecto requiere Token)", android.widget.Toast.LENGTH_LONG).show()
            }
        }

        override fun onConnectionStateChanged(state: Int, reason: Int) {
            android.util.Log.d("AgoraCallManager", "Connection state: $state, reason: $reason")
            val handler = android.os.Handler(android.os.Looper.getMainLooper())
            handler.post {
                if (state == 5) { // CONNECTION_STATE_FAILED
                    android.widget.Toast.makeText(context, "Fallo de conexión Agora. Razón: $reason", android.widget.Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    override fun initEngine(): Boolean {
        if (!enabled) {
            android.util.Log.w("AgoraCallManager", "Llamadas desactivadas (FEATURE_LLAMADAS o AGORA_APP_ID); no se inicia Agora")
            return false
        }
        if (rtcEngine != null) return true
        android.util.Log.d("AgoraCallManager", "initEngine() called (appId length=${appId.length})")
        
        // Force-load the core Agora native library before initialization
        try {
            System.loadLibrary("agora-rtc-sdk")
            android.util.Log.d("AgoraCallManager", "Native library agora-rtc-sdk loaded successfully")
        } catch (e: UnsatisfiedLinkError) {
            android.util.Log.e("AgoraCallManager", "Failed to load native library: ${e.message}")
        }
        
        // Try simplified constructor first (more reliable)
        try {
            rtcEngine = RtcEngine.create(this@AgoraCallManager.context.applicationContext, appId, rtcEventHandler)
            rtcEngine?.setChannelProfile(io.agora.rtc2.Constants.CHANNEL_PROFILE_COMMUNICATION)
            android.util.Log.d("AgoraCallManager", "initEngine() SUCCESS - RtcEngine created via simple constructor")
            return true
        } catch (e: Exception) {
            android.util.Log.e("AgoraCallManager", "initEngine() simple constructor FAILED: ${e.message}")
        }
        
        // Fallback to config-based constructor
        try {
            val config = RtcEngineConfig().apply {
                mContext = this@AgoraCallManager.context.applicationContext
                mAppId = appId
                mEventHandler = rtcEventHandler
            }
            rtcEngine = RtcEngine.create(config)
            rtcEngine?.setChannelProfile(io.agora.rtc2.Constants.CHANNEL_PROFILE_COMMUNICATION)
            android.util.Log.d("AgoraCallManager", "initEngine() SUCCESS - RtcEngine created via config constructor")
            return true
        } catch (e: Exception) {
            android.util.Log.e("AgoraCallManager", "initEngine() config constructor ALSO FAILED: ${e.message}", e)
            return false
        }
    }

    override fun joinCall(channelName: String, isVideo: Boolean) {
        if (!enabled) return
        initEngine()
        val engine = rtcEngine ?: return
        
        android.util.Log.d("AgoraCallManager", "Joining channel: $channelName (Video: $isVideo)")
        
        engine.enableAudio()
        if (isVideo) {
            engine.enableVideo()
            engine.startPreview()
        } else {
            engine.disableVideo()
        }
        
        // Configurar opciones de media en Agora RTC 4.x para publicar y suscribirse en modo comunicación
        val options = io.agora.rtc2.ChannelMediaOptions().apply {
            channelProfile = io.agora.rtc2.Constants.CHANNEL_PROFILE_COMMUNICATION
            publishCameraTrack = isVideo
            publishMicrophoneTrack = true
            autoSubscribeAudio = true
            autoSubscribeVideo = true
        }
        
        val token = tokenProvider(channelName)
        val tokenToUse = if (token.isEmpty()) null else token

        // Token emitido por el servidor (Cloud Function) o nulo si el proyecto de Agora no lo exige
        engine.joinChannel(tokenToUse, channelName, 0, options)
    }

    // Usamos TextureView (no SurfaceView): se compone dentro de la jerarquía
    // normal de vistas, así que cada recuadro recorta a su celda y no se
    // producen los artefactos verdes ni el "sangrado" entre mitades de pantalla
    // que sí ocurren al solapar varias SurfaceView.
    override fun setupLocalVideo(container: FrameLayout) {
        initEngine()
        val engine = rtcEngine ?: return
        container.removeAllViews()
        val textureView = TextureView(context)
        textureView.layoutParams = FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT,
            FrameLayout.LayoutParams.MATCH_PARENT
        )
        container.addView(textureView)
        engine.setupLocalVideo(VideoCanvas(textureView, VideoCanvas.RENDER_MODE_HIDDEN, 0))
    }

    override fun setupRemoteVideo(container: FrameLayout, uid: Int) {
        initEngine()
        val engine = rtcEngine ?: return
        container.removeAllViews()
        val textureView = TextureView(context)
        textureView.layoutParams = FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT,
            FrameLayout.LayoutParams.MATCH_PARENT
        )
        container.addView(textureView)
        engine.setupRemoteVideo(VideoCanvas(textureView, VideoCanvas.RENDER_MODE_HIDDEN, uid))
    }

    override fun setMute(isMuted: Boolean) {
        rtcEngine?.muteLocalAudioStream(isMuted)
    }

    override fun setCameraEnabled(isEnabled: Boolean) {
        // No usar disableVideo(): apaga el módulo completo e impide
        // seguir viendo el video del otro usuario. Solo se silencia
        // el stream local.
        rtcEngine?.muteLocalVideoStream(!isEnabled)
        if (isEnabled) {
            rtcEngine?.startPreview()
        } else {
            rtcEngine?.stopPreview()
        }
    }

    override fun setSpeakerphone(isEnabled: Boolean) {
        rtcEngine?.setEnableSpeakerphone(isEnabled)
    }

    override fun switchCamera() {
        rtcEngine?.switchCamera()
    }

    override fun leaveCall() {
        try {
            rtcEngine?.stopPreview()
            rtcEngine?.leaveChannel()
        } catch (e: Exception) {
            e.printStackTrace()
        }
        RtcEngine.destroy()
        rtcEngine = null
    }
}
