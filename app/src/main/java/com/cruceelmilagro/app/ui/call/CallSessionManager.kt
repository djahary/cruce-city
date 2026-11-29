package com.cruceelmilagro.app.ui.call

import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.media.ToneGenerator
import android.os.Handler
import android.os.Looper
import android.util.Log
import com.cruceelmilagro.app.BuildConfig
import com.cruceelmilagro.app.ui.chat.FabricaMotorLlamadas
import com.cruceelmilagro.app.ui.chat.MotorLlamadas
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.firestore.SetOptions

/**
 * Única fuente de verdad para llamadas y videollamadas (1 a 1 y grupales).
 *
 * - Posee el motor de Agora (sobrevive a Activities/Fragments → la llamada
 *   sigue fluida en segundo plano junto con [CallService]).
 * - Centraliza ringtone (entrante) y ringback (saliente).
 * - Señalización 1:1 en chats/{chatId}.activeCall.
 * - Registro de participantes en calls/{channelId} (nombres, fotos, uid Agora).
 * - Invitaciones grupales en users/{uid}/callInvites/{channelId} (máx 5).
 * - Estados remotos (micrófono silenciado / cámara apagada) vía eventos Agora.
 */
object CallSessionManager {

    private const val TAG = "CallSessionManager"
    private const val OUTGOING_TIMEOUT_MS = 45_000L
    private const val EMPTY_CALL_GRACE_MS = 8_000L
    const val MAX_PARTICIPANTS = 5

    enum class State { IDLE, OUTGOING, INCOMING, CONNECTED }

    data class Participant(
        val firebaseUid: String = "",
        val name: String = "Vecino",
        val photo: String = "",
        val agoraUid: Int = -1,
        var micMuted: Boolean = false,
        var camOff: Boolean = false
    )

    interface Listener {
        fun onStateChanged(state: State, statusText: String)
        fun onRemoteUserJoined(uid: Int)
        fun onRemoteUserLeft(uid: Int)
        fun onCallFinished(reason: String)
        /** Cambió el registro de participantes (nombres/cantidad). */
        fun onParticipantsChanged() {}
        /** Un usuario remoto silenció/reactivó su micrófono. */
        fun onRemoteAudioMuted(agoraUid: Int, name: String, muted: Boolean) {}
        /** Un usuario remoto apagó/encendió su cámara. */
        fun onRemoteVideoMuted(agoraUid: Int, name: String, muted: Boolean) {}
    }

    // ── Estado de la sesión ──────────────────────────────────────────────
    @Volatile var state: State = State.IDLE
        private set
    var chatId: String = ""; private set        // = nombre del canal Agora
    var peerUid: String = ""; private set
    var peerName: String = ""; private set
    var peerPhoto: String = ""; private set
    var isVideo: Boolean = false; private set
    var isCaller: Boolean = false; private set
    var isInvitee: Boolean = false; private set
    var connectedAt: Long = 0L; private set

    /** uid Agora propio (asignado al entrar al canal). */
    var localAgoraUid: Int = -1; private set

    /** uids Agora remotos actualmente en el canal. */
    val remoteUids = linkedSetOf<Int>()

    /** Registro de participantes: firebaseUid → Participant. */
    val participants = linkedMapOf<String, Participant>()

    /** Una vez que la llamada supera 2 personas, queda en modo grupal. */
    var isGroupCall: Boolean = false; private set

    // Toggles (persisten al recrear la Activity)
    var isMuted = false; private set
    var isSpeakerOn = false; private set
    var isCamOn = true; private set

    var agora: MotorLlamadas? = null
        private set

    var uiListener: Listener? = null

    private var appContext: Context? = null
    private var myName = ""
    private var myPhoto = ""
    private var ringtonePlayer: MediaPlayer? = null
    private var ringbackTone: ToneGenerator? = null
    private var signalListener: ListenerRegistration? = null
    private var callDocListener: ListenerRegistration? = null
    private val sentInvites = mutableSetOf<String>()
    private val mainHandler = Handler(Looper.getMainLooper())
    private var timeoutRunnable: Runnable? = null
    private var emptyCallRunnable: Runnable? = null

    private val db get() = FirebaseFirestore.getInstance()
    private val auth get() = FirebaseAuth.getInstance()

    val isBusy: Boolean get() = state != State.IDLE

    /** Participantes remotos actualmente unidos (sin contarme). */
    val joinedCount: Int get() = remoteUids.size + 1

    fun participantByAgoraUid(agoraUid: Int): Participant? =
        participants.values.firstOrNull { it.agoraUid == agoraUid }

    // ── Llamada saliente 1:1 ─────────────────────────────────────────────
    fun startOutgoingCall(
        context: Context,
        chatId: String,
        peerUid: String,
        peerName: String,
        peerPhoto: String,
        isVideo: Boolean
    ) {
        if (!BuildConfig.FEATURE_LLAMADAS) return // spec 013: llamadas en pausa
        if (isBusy) return
        val currentUid = auth.currentUser?.uid ?: return
        appContext = context.applicationContext

        resetSession(chatId, peerUid, peerName, peerPhoto, isVideo)
        isCaller = true
        state = State.OUTGOING

        startRingback()
        setSelfInCallFlag(true)
        fetchMyProfile()

        val writeOutgoingCall = { callerName: String ->
            val callData = mapOf(
                "callerId" to currentUid,
                "callerName" to callerName,
                "receiverId" to peerUid,
                "status" to "ringing",
                "type" to if (isVideo) "video" else "voice",
                "timestamp" to System.currentTimeMillis()
            )
            val chatData = mapOf(
                "participants" to listOf(currentUid, peerUid),
                "activeCall" to callData
            )
            db.collection("chats").document(chatId)
                .set(chatData, SetOptions.merge())

            val notifTitle = if (isVideo) "Videollamada entrante 🎥" else "Llamada entrante 📞"
            db.collection("users").document(peerUid).collection("notificaciones").add(
                mapOf(
                    "titulo" to notifTitle,
                    "descripcion" to "$callerName te está llamando...",
                    "timestamp" to System.currentTimeMillis(),
                    "tipo" to "llamada",
                    "leida" to false
                )
            )
        }

        db.collection("users").document(currentUid).get()
            .addOnSuccessListener { callerDoc ->
                val callerName = callerDoc.getString("nombre") ?: "Vecino"
                myName = callerName
                myPhoto = callerDoc.getString("fotoPerfil") ?: ""
                writeOutgoingCall(callerName)
            }
            .addOnFailureListener {
                // Aunque no se pueda leer el perfil, la llamada debe iniciarse.
                writeOutgoingCall(myName.ifEmpty { "Vecino" })
            }

        attachSignalListener()
        scheduleOutgoingTimeout()
        notifyState("Llamando...")

        context.startActivity(Intent(context, CallActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        })
    }

    // ── Llamada entrante 1:1 ─────────────────────────────────────────────
    fun handleIncomingCall(
        context: Context,
        chatId: String,
        callerId: String,
        callerName: String,
        callerPhoto: String,
        isVideo: Boolean
    ): Boolean {
        if (!BuildConfig.FEATURE_LLAMADAS) return false // spec 013: llamadas en pausa
        if (state == State.INCOMING && this.chatId == chatId) return true

        if (isBusy) {
            db.collection("chats").document(chatId)
                .update("activeCall.status", "busy")
            return false
        }

        appContext = context.applicationContext
        resetSession(chatId, callerId, callerName, callerPhoto, isVideo)
        isCaller = false
        state = State.INCOMING

        startRingtone()
        setSelfInCallFlag(true)
        fetchMyProfile()
        attachSignalListener()
        notifyState("Llamada entrante...")
        return true
    }

    // ── Invitación a llamada grupal (lado invitado) ──────────────────────
    fun handleIncomingInvite(
        context: Context,
        channelId: String,
        fromUid: String,
        fromName: String,
        isVideo: Boolean
    ): Boolean {
        if (!BuildConfig.FEATURE_LLAMADAS) return false // spec 013: llamadas en pausa
        if (state == State.INCOMING && this.chatId == channelId) return true

        if (isBusy) {
            // Ocupado: rechazo silencioso de la invitación
            auth.currentUser?.uid?.let { me ->
                db.collection("users").document(me)
                    .collection("callInvites").document(channelId).delete()
            }
            return false
        }

        appContext = context.applicationContext
        resetSession(channelId, fromUid, fromName, "", isVideo)
        isCaller = false
        isInvitee = true
        state = State.INCOMING

        startRingtone()
        setSelfInCallFlag(true)
        fetchMyProfile()
        // Los invitados no escuchan activeCall del chat 1:1:
        // su ciclo de vida depende del canal (modo grupal).
        notifyState("Invitación a llamada grupal...")
        return true
    }

    fun acceptCall() {
        if (state != State.INCOMING) return
        stopSounds()
        if (isInvitee) {
            acceptInvite()
        } else {
            // El cambio a "connected" dispara connect() en ambos lados
            db.collection("chats").document(chatId).update("activeCall.status", "connected")
        }
    }

    private fun acceptInvite() {
        val me = auth.currentUser?.uid ?: return
        db.collection("calls").document(chatId).get()
            .addOnSuccessListener { doc ->
                val current = (doc.get("participants") as? Map<*, *>)?.size ?: 0
                if (current >= MAX_PARTICIPANTS) {
                    db.collection("users").document(me)
                        .collection("callInvites").document(chatId).delete()
                    finishCall("La llamada está llena (máx. $MAX_PARTICIPANTS)")
                } else {
                    db.collection("users").document(me)
                        .collection("callInvites").document(chatId).delete()
                    isGroupCall = true
                    connect()
                }
            }
            .addOnFailureListener {
                isGroupCall = true
                connect()
            }
    }

    fun declineCall() {
        if (state != State.INCOMING) return
        if (isInvitee) {
            auth.currentUser?.uid?.let { me ->
                db.collection("users").document(me)
                    .collection("callInvites").document(chatId).delete()
            }
        } else {
            db.collection("chats").document(chatId).update("activeCall.status", "declined")
        }
        finishCall("Llamada rechazada")
    }

    /** Cuelga la llamada (cualquier estado). */
    fun endCall() {
        if (state == State.IDLE) return
        if (state == State.INCOMING) {
            declineCall()
            return
        }
        if (isGroupCall && state == State.CONNECTED) {
            // En grupo: salir no corta la llamada de los demás
            finishCall("Saliste de la llamada")
            return
        }
        // 1:1 → terminar para ambos
        db.collection("chats").document(chatId)
            .update("activeCall", FieldValue.delete())
        finishCall("Llamada finalizada")
    }

    // ── Invitar amigos (máx 5 en total) ──────────────────────────────────
    fun inviteFriend(friendUid: String, onResult: (Boolean, String) -> Unit) {
        if (state != State.CONNECTED) {
            onResult(false, "Aún no estás en la llamada")
            return
        }
        val me = auth.currentUser?.uid ?: return
        db.collection("calls").document(chatId).get()
            .addOnSuccessListener { doc ->
                val count = (doc.get("participants") as? Map<*, *>)?.size ?: 1
                val pending = sentInvites.size
                if (count + pending >= MAX_PARTICIPANTS) {
                    onResult(false, "Máximo $MAX_PARTICIPANTS personas por llamada")
                    return@addOnSuccessListener
                }
                // Verificar que el amigo no esté en otra llamada
                db.collection("users").document(friendUid).get()
                    .addOnSuccessListener { friendDoc ->
                        if (friendDoc.getBoolean("enLlamada") == true) {
                            onResult(false, "${friendDoc.getString("nombre") ?: "El vecino"} está en otra llamada")
                            return@addOnSuccessListener
                        }
                        val inviteData = mapOf(
                            "channelId" to chatId,
                            "fromUid" to me,
                            "fromName" to myName.ifEmpty { "Vecino" },
                            "type" to if (isVideo) "video" else "voice",
                            "status" to "ringing",
                            "timestamp" to System.currentTimeMillis()
                        )
                        db.collection("users").document(friendUid)
                            .collection("callInvites").document(chatId)
                            .set(inviteData)
                            .addOnSuccessListener {
                                sentInvites.add(friendUid)
                                isGroupCall = true
                                db.collection("users").document(friendUid)
                                    .collection("notificaciones").add(
                                        mapOf(
                                            "titulo" to if (isVideo) "Invitación a videollamada 🎥" else "Invitación a llamada 📞",
                                            "descripcion" to "${myName.ifEmpty { "Un vecino" }} te invita a una llamada grupal",
                                            "timestamp" to System.currentTimeMillis(),
                                            "tipo" to "llamada",
                                            "leida" to false
                                        )
                                    )
                                onResult(true, "Invitación enviada")
                            }
                            .addOnFailureListener { onResult(false, "No se pudo enviar la invitación") }
                    }
                    .addOnFailureListener { onResult(false, "No se pudo verificar al vecino") }
            }
            .addOnFailureListener { onResult(false, "Error de conexión") }
    }

    // ── Conexión Agora ───────────────────────────────────────────────────
    private fun connect() {
        val ctx = appContext ?: return
        if (state == State.CONNECTED) return
        stopSounds()
        cancelOutgoingTimeout()
        state = State.CONNECTED
        connectedAt = System.currentTimeMillis()

        agora = FabricaMotorLlamadas.crear(ctx).also { mgr ->
            mgr.listener = object : MotorLlamadas.CallEventListener {
                override fun onJoinSuccess(localUid: Int) {
                    localAgoraUid = localUid
                    registerSelfInCallDoc(localUid)
                }

                override fun onUserJoined(uid: Int) {
                    remoteUids.add(uid)
                    cancelEmptyCallTimer()
                    mainHandler.post { uiListener?.onRemoteUserJoined(uid) }
                }

                override fun onUserOffline(uid: Int) {
                    remoteUids.remove(uid)
                    mainHandler.post { uiListener?.onRemoteUserLeft(uid) }
                    if (remoteUids.isEmpty() && state == State.CONNECTED) {
                        scheduleEmptyCallEnd()
                    }
                }

                override fun onRemoteAudioMuted(uid: Int, muted: Boolean) {
                    val p = participantByAgoraUid(uid)
                    p?.micMuted = muted
                    val name = p?.name ?: peerName
                    mainHandler.post { uiListener?.onRemoteAudioMuted(uid, name, muted) }
                }

                override fun onRemoteVideoMuted(uid: Int, muted: Boolean) {
                    val p = participantByAgoraUid(uid)
                    p?.camOff = muted
                    val name = p?.name ?: peerName
                    mainHandler.post { uiListener?.onRemoteVideoMuted(uid, name, muted) }
                }
            }
            mgr.joinCall(chatId, isVideo)
            isSpeakerOn = isVideo || isGroupCall
            mgr.setSpeakerphone(isSpeakerOn)
        }

        setSelfInCallFlag(true)
        attachCallDocListener()
        CallService.start(ctx)
        notifyState("Conectado")
    }

    // ── Registro de participantes (calls/{channelId}) ────────────────────
    private fun registerSelfInCallDoc(agoraUid: Int) {
        val me = auth.currentUser?.uid ?: return
        val register = {
            db.collection("calls").document(chatId).set(
                mapOf(
                    "type" to if (isVideo) "video" else "voice",
                    "active" to true,
                    "updatedAt" to System.currentTimeMillis(),
                    "participants" to mapOf(
                        me to mapOf(
                            "name" to myName.ifEmpty { "Vecino" },
                            "photo" to myPhoto,
                            "agoraUid" to agoraUid
                        )
                    )
                ),
                SetOptions.merge()
            )
        }
        if (myName.isEmpty()) {
            db.collection("users").document(me).get()
                .addOnSuccessListener { doc ->
                    myName = doc.getString("nombre") ?: "Vecino"
                    myPhoto = doc.getString("fotoPerfil") ?: ""
                    register()
                }
                .addOnFailureListener { register() }
        } else {
            register()
        }
    }

    private fun attachCallDocListener() {
        callDocListener?.remove()
        callDocListener = db.collection("calls").document(chatId)
            .addSnapshotListener { snapshot, error ->
                if (error != null || snapshot == null || state == State.IDLE) return@addSnapshotListener
                val raw = snapshot.get("participants") as? Map<*, *> ?: return@addSnapshotListener
                participants.clear()
                for ((k, v) in raw) {
                    val fbUid = k as? String ?: continue
                    val data = v as? Map<*, *> ?: continue
                    val agoraUid = (data["agoraUid"] as? Number)?.toInt() ?: -1
                    val existing = participants[fbUid]
                    participants[fbUid] = Participant(
                        firebaseUid = fbUid,
                        name = data["name"] as? String ?: "Vecino",
                        photo = data["photo"] as? String ?: "",
                        agoraUid = agoraUid,
                        micMuted = existing?.micMuted ?: false,
                        camOff = existing?.camOff ?: false
                    )
                }
                if (participants.size > 2) isGroupCall = true
                mainHandler.post { uiListener?.onParticipantsChanged() }
            }
    }

    private fun removeSelfFromCallDoc() {
        val me = auth.currentUser?.uid ?: return
        val id = chatId
        if (id.isEmpty()) return
        val callRef = db.collection("calls").document(id)
        callRef.update("participants.$me", FieldValue.delete())
            .addOnSuccessListener {
                callRef.get().addOnSuccessListener { doc ->
                    val remaining = (doc.get("participants") as? Map<*, *>)?.size ?: 0
                    if (remaining <= 1) {
                        callRef.delete()
                        if (remaining == 0) {
                            db.collection("chats").document(id)
                                .update("activeCall", FieldValue.delete())
                        }
                    }
                }
            }
    }

    // ── Señalización 1:1 (chats/{chatId}.activeCall) ─────────────────────
    private fun attachSignalListener() {
        signalListener?.remove()
        signalListener = db.collection("chats").document(chatId)
            .addSnapshotListener { snapshot, error ->
                if (error != null || state == State.IDLE) return@addSnapshotListener
                val activeCall = snapshot?.get("activeCall") as? Map<*, *>
                if (snapshot == null || !snapshot.exists() || activeCall == null) {
                    // CARRERA AL INICIAR LA LLAMADA SALIENTE:
                    // el listener se engancha antes de que el write de activeCall
                    // aterrice, así que la primera instantánea puede llegar vacía
                    // (incluso desde la caché local). Si la ignoráramos terminaríamos
                    // nuestra propia llamada al instante aunque al vecino sí le llegue.
                    // Mientras seamos el emisor y sigamos en OUTGOING no cortamos:
                    // el timeout de salida (OUTGOING_TIMEOUT_MS) cubre el caso real
                    // de "no contesta".
                    if (isCaller && state == State.OUTGOING) return@addSnapshotListener
                    // En modo grupal la llamada vive mientras el canal tenga gente
                    if (state != State.IDLE && !(isGroupCall && state == State.CONNECTED)) {
                        finishCall("Llamada finalizada")
                    }
                    return@addSnapshotListener
                }
                when (activeCall["status"] as? String) {
                    "connected" -> if (state != State.CONNECTED) connect()
                    "declined" -> if (isCaller) finishCall("Llamada rechazada")
                    "busy" -> if (isCaller) finishCall("$peerName está en otra llamada")
                    "ended" -> if (!(isGroupCall && state == State.CONNECTED)) finishCall("Llamada finalizada")
                }
            }
    }

    // ── Limpieza ─────────────────────────────────────────────────────────
    private fun finishCall(reason: String) {
        Log.d(TAG, "finishCall: $reason")
        stopSounds()
        cancelOutgoingTimeout()
        cancelEmptyCallTimer()
        signalListener?.remove(); signalListener = null
        callDocListener?.remove(); callDocListener = null

        agora?.leaveCall()
        agora = null

        if (state == State.CONNECTED) removeSelfFromCallDoc()

        // Borrar invitaciones pendientes que envié
        val id = chatId
        for (friend in sentInvites) {
            db.collection("users").document(friend)
                .collection("callInvites").document(id).delete()
        }
        sentInvites.clear()

        appContext?.let { CallService.stop(it) }
        setSelfInCallFlag(false)
        IncomingCallWatcher.cancelIncomingNotification(appContext)

        state = State.IDLE
        connectedAt = 0L
        localAgoraUid = -1
        remoteUids.clear()
        participants.clear()
        isGroupCall = false
        isInvitee = false
        mainHandler.post { uiListener?.onCallFinished(reason) }
    }

    private fun resetSession(
        chatId: String, peerUid: String, peerName: String, peerPhoto: String, isVideo: Boolean
    ) {
        this.chatId = chatId
        this.peerUid = peerUid
        this.peerName = peerName
        this.peerPhoto = peerPhoto
        this.isVideo = isVideo
        this.isInvitee = false
        this.isGroupCall = false
        this.localAgoraUid = -1
        remoteUids.clear()
        participants.clear()
        sentInvites.clear()
        isMuted = false
        isSpeakerOn = false
        isCamOn = true
    }

    private fun fetchMyProfile() {
        val me = auth.currentUser?.uid ?: return
        if (myName.isNotEmpty()) return
        db.collection("users").document(me).get()
            .addOnSuccessListener { doc ->
                myName = doc.getString("nombre") ?: "Vecino"
                myPhoto = doc.getString("fotoPerfil") ?: ""
            }
    }

    // ── Toggles ──────────────────────────────────────────────────────────
    fun toggleMute(): Boolean {
        isMuted = !isMuted
        agora?.setMute(isMuted)
        return isMuted
    }

    fun toggleSpeaker(): Boolean {
        isSpeakerOn = !isSpeakerOn
        agora?.setSpeakerphone(isSpeakerOn)
        return isSpeakerOn
    }

    fun toggleCamera(): Boolean {
        isCamOn = !isCamOn
        agora?.setCameraEnabled(isCamOn)
        return isCamOn
    }

    fun switchCamera() {
        agora?.switchCamera()
    }

    // ── Sonidos ──────────────────────────────────────────────────────────
    private fun startRingtone() {
        stopSounds()
        try {
            val ctx = appContext ?: return
            val uri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)
            ringtonePlayer = MediaPlayer().apply {
                setDataSource(ctx, uri)
                setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_NOTIFICATION_RINGTONE)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build()
                )
                isLooping = true
                prepare()
                start()
            }
        } catch (e: Exception) {
            Log.e(TAG, "startRingtone failed", e)
        }
    }

    private fun startRingback() {
        stopSounds()
        try {
            ringbackTone = ToneGenerator(AudioManager.STREAM_VOICE_CALL, 100)
            ringbackTone?.startTone(ToneGenerator.TONE_SUP_RINGTONE)
        } catch (e: Exception) {
            Log.e(TAG, "startRingback failed", e)
        }
    }

    private fun stopSounds() {
        try {
            ringtonePlayer?.let {
                if (it.isPlaying) it.stop()
                it.release()
            }
        } catch (_: Exception) {}
        ringtonePlayer = null
        try {
            ringbackTone?.stopTone()
            ringbackTone?.release()
        } catch (_: Exception) {}
        ringbackTone = null
    }

    // ── Estado "enLlamada" en Firestore ──────────────────────────────────
    private fun setSelfInCallFlag(inCall: Boolean) {
        val uid = auth.currentUser?.uid ?: return
        db.collection("users").document(uid)
            .update("enLlamada", inCall)
            .addOnFailureListener { Log.w(TAG, "No se pudo actualizar enLlamada", it) }
    }

    fun clearStaleInCallFlag() {
        if (!isBusy) setSelfInCallFlag(false)
    }

    // ── Timers ───────────────────────────────────────────────────────────
    private fun scheduleOutgoingTimeout() {
        cancelOutgoingTimeout()
        timeoutRunnable = Runnable {
            if (state == State.OUTGOING) {
                db.collection("chats").document(chatId)
                    .update("activeCall", FieldValue.delete())
                db.collection("users").document(peerUid).collection("notificaciones").add(
                    mapOf(
                        "titulo" to "Llamada perdida 📞",
                        "descripcion" to "Tienes una llamada perdida",
                        "timestamp" to System.currentTimeMillis(),
                        "tipo" to "llamada",
                        "leida" to false
                    )
                )
                finishCall("No contesta")
            }
        }
        mainHandler.postDelayed(timeoutRunnable!!, OUTGOING_TIMEOUT_MS)
    }

    private fun cancelOutgoingTimeout() {
        timeoutRunnable?.let { mainHandler.removeCallbacks(it) }
        timeoutRunnable = null
    }

    /** Si me quedo solo en el canal un rato, la llamada termina. */
    private fun scheduleEmptyCallEnd() {
        cancelEmptyCallTimer()
        emptyCallRunnable = Runnable {
            if (state == State.CONNECTED && remoteUids.isEmpty()) {
                if (!isGroupCall) {
                    db.collection("chats").document(chatId)
                        .update("activeCall", FieldValue.delete())
                }
                finishCall("Llamada finalizada")
            }
        }
        mainHandler.postDelayed(emptyCallRunnable!!, EMPTY_CALL_GRACE_MS)
    }

    private fun cancelEmptyCallTimer() {
        emptyCallRunnable?.let { mainHandler.removeCallbacks(it) }
        emptyCallRunnable = null
    }

    private fun notifyState(statusText: String) {
        mainHandler.post { uiListener?.onStateChanged(state, statusText) }
    }
}
