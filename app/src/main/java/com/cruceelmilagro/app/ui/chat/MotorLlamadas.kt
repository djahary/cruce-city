package com.cruceelmilagro.app.ui.chat

import android.content.Context
import android.widget.FrameLayout

/**
 * Motor de audio y video de las llamadas (spec 012, decisión 0016). La app habla con esta interfaz y **no** con ninguna librería:
 * mientras las llamadas están en pausa la implementación es [MotorLlamadasVacio] (no hace nada) y el APK no lleva el SDK de
 * Agora (≈ 238 MB de bibliotecas nativas). El código de Agora se conserva en `app/src/agora/` (ver su `LEEME.md`).
 */
interface MotorLlamadas {

    interface CallEventListener {
        fun onUserJoined(uid: Int)
        fun onUserOffline(uid: Int)
        /** uid local asignado por el motor al entrar al canal. */
        fun onJoinSuccess(localUid: Int) {}
        /** El usuario remoto [uid] silenció (true) o reactivó (false) su micrófono. */
        fun onRemoteAudioMuted(uid: Int, muted: Boolean) {}
        /** El usuario remoto [uid] apagó (true) o encendió (false) su cámara. */
        fun onRemoteVideoMuted(uid: Int, muted: Boolean) {}
    }

    /** Proveedor del token del canal (en la reactivación: una Cloud Function, spec 013). */
    var tokenProvider: (channelName: String) -> String
    var listener: CallEventListener?

    fun initEngine(): Boolean
    fun joinCall(channelName: String, isVideo: Boolean)
    fun setupLocalVideo(container: FrameLayout)
    fun setupRemoteVideo(container: FrameLayout, uid: Int)
    fun setMute(isMuted: Boolean)
    fun setCameraEnabled(isEnabled: Boolean)
    fun setSpeakerphone(isEnabled: Boolean)
    fun switchCamera()
    fun leaveCall()
}

/** Implementación vacía: no inicia nada ni conecta con ningún servicio. Es la que va en el APK mientras las llamadas estén en pausa. */
class MotorLlamadasVacio(@Suppress("unused") private val context: Context) : MotorLlamadas {
    override var tokenProvider: (channelName: String) -> String = { "" }
    override var listener: MotorLlamadas.CallEventListener? = null

    override fun initEngine(): Boolean = false
    override fun joinCall(channelName: String, isVideo: Boolean) {}
    override fun setupLocalVideo(container: FrameLayout) {}
    override fun setupRemoteVideo(container: FrameLayout, uid: Int) {}
    override fun setMute(isMuted: Boolean) {}
    override fun setCameraEnabled(isEnabled: Boolean) {}
    override fun setSpeakerphone(isEnabled: Boolean) {}
    override fun switchCamera() {}
    override fun leaveCall() {}
}

/** Único lugar que decide qué motor se usa. Para reactivar Agora basta devolver aquí `AgoraCallManager(context)` (ver `app/src/agora/LEEME.md`). */
object FabricaMotorLlamadas {
    fun crear(context: Context): MotorLlamadas = MotorLlamadasVacio(context)
}
