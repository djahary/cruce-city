package com.cruceelmilagro.app.ui.call

import com.cruceelmilagro.app.utils.cruceColor

import android.annotation.SuppressLint
import android.app.KeyguardManager
import android.content.Context
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.view.animation.AlphaAnimation
import android.view.animation.Animation
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import com.bumptech.glide.Glide
import com.cruceelmilagro.app.R
import com.cruceelmilagro.app.databinding.ActivityCallBinding
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import java.util.Locale

/**
 * Pantalla única de llamada (entrante, saliente, conectada, 1:1 y grupal).
 * No posee la llamada: solo refleja el estado de [CallSessionManager],
 * por eso puede cerrarse/recrearse sin cortar la llamada.
 */
class CallActivity : AppCompatActivity(), CallSessionManager.Listener {

    companion object {
        const val ACTION_ACCEPT = "com.cruceelmilagro.app.call.ACCEPT"
        private const val PERMISSION_REQUEST = 101
    }

    private lateinit var binding: ActivityCallBinding
    private val timerHandler = Handler(Looper.getMainLooper())
    private var timerRunnable: Runnable? = null
    private var noticeRunnable: Runnable? = null
    private var pendingAccept = false
    private var finishing = false

    // Auto-ocultado del panel de control (estilo WhatsApp): se esconde solo
    // tras unos segundos y reaparece al tocar la pantalla.
    private val autoHideMs = 4000L
    private var controlsHideRunnable: Runnable? = null

    /** Celdas del grid de video: agoraUid → vistas de la celda. */
    private data class VideoCell(
        val root: FrameLayout,
        val videoContainer: FrameLayout,
        val camOffOverlay: LinearLayout,
        val camOffText: TextView,
        val nameLabel: TextView,
        val micBadge: ImageView
    )

    private val videoCells = linkedMapOf<Int, VideoCell>()
    private lateinit var videoGrid: LinearLayout

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        if (CallSessionManager.state == CallSessionManager.State.IDLE) {
            finish()
            return
        }

        setupLockScreenFlags()

        binding = ActivityCallBinding.inflate(layoutInflater)
        setContentView(binding.root)

        videoGrid = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT
            )
        }
        binding.flRemoteVideoContainer.addView(videoGrid)

        pendingAccept = intent?.action == ACTION_ACCEPT
        CallSessionManager.uiListener = this

        bindPeerInfo()
        setupControls()
        renderState()
        requestCallPermissionsIfNeeded()

        IncomingCallWatcher.cancelIncomingNotification(this)

        if (pendingAccept) tryAccept()
    }

    // ── Pantalla bloqueada / siempre encendida ───────────────────────────
    private fun setupLockScreenFlags() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            setShowWhenLocked(true)
            setTurnScreenOn(true)
            (getSystemService(Context.KEYGUARD_SERVICE) as KeyguardManager)
                .requestDismissKeyguard(this, null)
        } else {
            @Suppress("DEPRECATION")
            window.addFlags(
                WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or
                    WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON
            )
        }
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    }

    // ── Info del interlocutor ────────────────────────────────────────────
    private fun bindPeerInfo() {
        val name = CallSessionManager.peerName
        binding.tvCallPeerName.text = name
        binding.tvCallInitial.text = name.firstOrNull()?.toString()?.uppercase() ?: "V"
        binding.tvCallType.text = when {
            CallSessionManager.isGroupCall && CallSessionManager.isVideo -> "Videollamada grupal"
            CallSessionManager.isGroupCall -> "Llamada grupal"
            CallSessionManager.isVideo -> "Videollamada"
            else -> "Llamada de voz"
        }

        val photo = CallSessionManager.peerPhoto
        if (photo.isNotEmpty()) {
            loadAvatar(photo)
        } else if (CallSessionManager.peerUid.isNotEmpty()) {
            FirebaseFirestore.getInstance().collection("users")
                .document(CallSessionManager.peerUid).get()
                .addOnSuccessListener { doc ->
                    if (!isDestroyed) doc.getString("fotoPerfil")
                        ?.takeIf { it.isNotEmpty() }
                        ?.let { loadAvatar(it) }
                }
        }
    }

    private fun loadAvatar(fotoPerfil: String) {
        try {
            val base64 = if (fotoPerfil.contains(",")) fotoPerfil.substringAfter(",") else fotoPerfil
            val bytes = android.util.Base64.decode(base64, android.util.Base64.DEFAULT)
            Glide.with(this).asBitmap().load(bytes).circleCrop().into(binding.ivCallAvatar)
            binding.tvCallInitial.visibility = View.GONE
            binding.ivCallAvatar.visibility = View.VISIBLE
        } catch (_: Exception) {
            binding.tvCallInitial.visibility = View.VISIBLE
            binding.ivCallAvatar.visibility = View.GONE
        }
    }

    // ── Controles ────────────────────────────────────────────────────────
    private fun setupControls() {
        binding.btnEndCall.setOnClickListener { CallSessionManager.endCall() }
        binding.btnAcceptCall.setOnClickListener { tryAccept() }

        binding.ibCallMute.setOnClickListener {
            val muted = CallSessionManager.toggleMute()
            applyToggleTint(binding.ibCallMute, muted, R.color.cruce_error)
            binding.ibCallMute.setImageResource(
                if (muted) R.drawable.ic_mic_off else R.drawable.ic_mic
            )
        }

        binding.ibCallSpeaker.setOnClickListener {
            val on = CallSessionManager.toggleSpeaker()
            applyToggleTint(binding.ibCallSpeaker, on, R.color.cruce_success)
        }

        binding.ibCallCamOff.setOnClickListener {
            val camOn = CallSessionManager.toggleCamera()
            applyToggleTint(binding.ibCallCamOff, !camOn, R.color.cruce_error)
            binding.ibCallCamOff.setImageResource(
                if (camOn) R.drawable.ic_camera else R.drawable.ic_videocam_off
            )
            binding.cvLocalVideoCard.visibility = if (camOn) View.VISIBLE else View.GONE
        }

        binding.ibCallSwitchCam.setOnClickListener { CallSessionManager.switchCamera() }
        binding.ibCallInvite.setOnClickListener { showInviteSheet() }

        // Tocar la pantalla muestra/oculta el panel (solo con la llamada activa).
        binding.root.setOnClickListener {
            if (CallSessionManager.state == CallSessionManager.State.CONNECTED) toggleControls()
        }

        makePipDraggable()
    }

    // ── Mostrar / ocultar panel de control ───────────────────────────────
    private fun showControls(autoHide: Boolean) {
        cancelAutoHide()
        binding.llBottomBar.apply {
            visibility = View.VISIBLE
            animate().alpha(1f).setDuration(180).start()
        }
        binding.llTopInfo.animate().alpha(1f).setDuration(180).start()
        if (autoHide) scheduleAutoHide()
    }

    private fun hideControls() {
        cancelAutoHide()
        binding.llBottomBar.animate().alpha(0f).setDuration(220)
            .withEndAction {
                if (!isDestroyed) binding.llBottomBar.visibility = View.INVISIBLE
            }.start()
        // El nombre/cronómetro se atenúan, no desaparecen.
        binding.llTopInfo.animate().alpha(0.25f).setDuration(220).start()
    }

    private fun toggleControls() {
        val visible = binding.llBottomBar.visibility == View.VISIBLE &&
            binding.llBottomBar.alpha > 0.5f
        if (visible) hideControls() else showControls(autoHide = true)
    }

    private fun scheduleAutoHide() {
        controlsHideRunnable = Runnable {
            if (!isDestroyed && !finishing &&
                CallSessionManager.state == CallSessionManager.State.CONNECTED
            ) hideControls()
        }
        timerHandler.postDelayed(controlsHideRunnable!!, autoHideMs)
    }

    private fun cancelAutoHide() {
        controlsHideRunnable?.let { timerHandler.removeCallbacks(it) }
        controlsHideRunnable = null
    }

    private fun applyToggleTint(view: View, active: Boolean, @androidx.annotation.ColorRes activeColor: Int) {
        view.backgroundTintList = ColorStateList.valueOf(
            if (active) cruceColor(activeColor) else cruceColor(R.color.cruce_surface_variant)
        )
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun makePipDraggable() {
        var dX = 0f; var dY = 0f
        var downX = 0f; var downY = 0f
        binding.cvLocalVideoCard.setOnTouchListener { v, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    dX = v.x - event.rawX
                    dY = v.y - event.rawY
                    downX = event.rawX
                    downY = event.rawY
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val parent = v.parent as View
                    v.x = (event.rawX + dX).coerceIn(0f, (parent.width - v.width).toFloat())
                    v.y = (event.rawY + dY).coerceIn(0f, (parent.height - v.height).toFloat())
                    true
                }
                MotionEvent.ACTION_UP -> {
                    if (kotlin.math.abs(event.rawX - downX) < 10 &&
                        kotlin.math.abs(event.rawY - downY) < 10
                    ) CallSessionManager.switchCamera()
                    true
                }
                else -> false
            }
        }
    }

    // ── Invitar amigos ───────────────────────────────────────────────────
    private fun showInviteSheet() {
        if (CallSessionManager.state != CallSessionManager.State.CONNECTED) {
            Toast.makeText(this, "Espera a que la llamada se conecte", Toast.LENGTH_SHORT).show()
            return
        }
        val me = FirebaseAuth.getInstance().currentUser?.uid ?: return
        val db = FirebaseFirestore.getInstance()

        val sheet = BottomSheetDialog(this)
        val pad = (16 * resources.displayMetrics.density).toInt()
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pad, pad, pad, pad * 2)
            setBackgroundColor(cruceColor(R.color.cruce_surface))
        }

        val inCallCount = CallSessionManager.participants.size.coerceAtLeast(1)
        val title = TextView(this).apply {
            text = "Invitar amigos a la llamada  ($inCallCount/${CallSessionManager.MAX_PARTICIPANTS})"
            setTextColor(cruceColor(R.color.cruce_text_primary))
            textSize = 17f
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            setPadding(0, 0, 0, pad)
        }
        container.addView(title)

        val loading = TextView(this).apply {
            text = "Cargando amigos..."
            setTextColor(cruceColor(R.color.cruce_text_secondary))
        }
        container.addView(loading)
        sheet.setContentView(container)
        sheet.show()

        db.collection("users").document(me).collection("amigos").limit(25).get()
            .addOnSuccessListener { friendsSnap ->
                container.removeView(loading)
                val friendUids = friendsSnap.documents.map { it.id }
                    .filter { it !in CallSessionManager.participants.keys }
                if (friendUids.isEmpty()) {
                    container.addView(TextView(this).apply {
                        text = "No tienes amigos disponibles para invitar"
                        setTextColor(cruceColor(R.color.cruce_text_secondary))
                    })
                    return@addOnSuccessListener
                }
                for (friendUid in friendUids) {
                    db.collection("users").document(friendUid).get()
                        .addOnSuccessListener inner@{ userDoc ->
                            if (!sheet.isShowing) return@inner
                            val friendName = userDoc.getString("nombre") ?: "Vecino"
                            container.addView(buildFriendRow(friendUid, friendName, pad))
                        }
                }
            }
            .addOnFailureListener {
                loading.text = "No se pudieron cargar tus amigos"
            }
    }

    private fun buildFriendRow(friendUid: String, friendName: String, pad: Int): LinearLayout {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, pad / 2, 0, pad / 2)
        }
        row.addView(TextView(this).apply {
            text = friendName
            setTextColor(cruceColor(R.color.blanco))
            textSize = 15f
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        })
        val inviteBtn = com.google.android.material.button.MaterialButton(this).apply {
            text = "Invitar"
            textSize = 13f
            backgroundTintList = ColorStateList.valueOf(cruceColor(R.color.cruce_primary))
        }
        inviteBtn.setOnClickListener {
            inviteBtn.isEnabled = false
            inviteBtn.text = "Enviando..."
            CallSessionManager.inviteFriend(friendUid) { ok, msg ->
                runOnUiThread {
                    Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
                    if (ok) {
                        inviteBtn.text = "Invitado ✓"
                        binding.tvCallType.text =
                            if (CallSessionManager.isVideo) "Videollamada grupal" else "Llamada grupal"
                    } else {
                        inviteBtn.isEnabled = true
                        inviteBtn.text = "Invitar"
                    }
                }
            }
        }
        row.addView(inviteBtn)
        return row
    }

    // ── Aceptar con permisos ─────────────────────────────────────────────
    private fun requiredPermissions(): List<String> {
        val perms = mutableListOf(android.Manifest.permission.RECORD_AUDIO)
        if (CallSessionManager.isVideo) perms.add(android.Manifest.permission.CAMERA)
        return perms
    }

    private fun missingPermissions(): List<String> = requiredPermissions().filter {
        ContextCompat.checkSelfPermission(this, it) != PackageManager.PERMISSION_GRANTED
    }

    private fun requestCallPermissionsIfNeeded() {
        val missing = missingPermissions()
        if (missing.isNotEmpty()) {
            ActivityCompat.requestPermissions(this, missing.toTypedArray(), PERMISSION_REQUEST)
        }
    }

    private fun tryAccept() {
        val missing = missingPermissions()
        if (missing.isNotEmpty()) {
            pendingAccept = true
            Toast.makeText(this, "Concede los permisos para contestar", Toast.LENGTH_SHORT).show()
            ActivityCompat.requestPermissions(this, missing.toTypedArray(), PERMISSION_REQUEST)
        } else {
            pendingAccept = false
            CallSessionManager.acceptCall()
        }
    }

    override fun onRequestPermissionsResult(
        requestCode: Int, permissions: Array<out String>, grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == PERMISSION_REQUEST) {
            val allGranted = grantResults.isNotEmpty() &&
                grantResults.all { it == PackageManager.PERMISSION_GRANTED }
            if (allGranted && pendingAccept) {
                tryAccept()
            } else if (!allGranted) {
                Toast.makeText(this, "Sin permisos no se puede usar audio/video", Toast.LENGTH_SHORT).show()
            }
        }
    }

    // ── Render según estado ──────────────────────────────────────────────
    private fun renderState() {
        when (CallSessionManager.state) {
            CallSessionManager.State.INCOMING -> {
                binding.tvCallStatus.text =
                    if (CallSessionManager.isInvitee) "Invitación a llamada grupal..."
                    else "Llamada entrante..."
                binding.llAcceptGroup.visibility = View.VISIBLE
                binding.tvDeclineLabel.visibility = View.VISIBLE
                binding.llControlsPanel.visibility = View.GONE
                showControls(autoHide = false) // contestar/colgar siempre visibles
                startRipple()
            }
            CallSessionManager.State.OUTGOING -> {
                binding.tvCallStatus.text = "Llamando..."
                binding.llAcceptGroup.visibility = View.GONE
                binding.tvDeclineLabel.visibility = View.GONE
                binding.llControlsPanel.visibility = View.GONE
                showControls(autoHide = false) // colgar siempre visible
                startRipple()
            }
            CallSessionManager.State.CONNECTED -> showConnectedUi()
            CallSessionManager.State.IDLE -> finish()
        }
    }

    private fun showConnectedUi() {
        binding.llAcceptGroup.visibility = View.GONE
        binding.tvDeclineLabel.visibility = View.GONE
        binding.llControlsPanel.visibility = View.VISIBLE
        stopRipple()
        startTimer()
        // Mostrar el panel y empezar la cuenta para ocultarlo solo.
        showControls(autoHide = true)

        applyToggleTint(binding.ibCallMute, CallSessionManager.isMuted, R.color.cruce_error)
        applyToggleTint(binding.ibCallSpeaker, CallSessionManager.isSpeakerOn, R.color.cruce_success)
        applyToggleTint(binding.ibCallCamOff, !CallSessionManager.isCamOn, R.color.cruce_error)

        if (CallSessionManager.isVideo) {
            binding.ibCallCamOff.visibility = View.VISIBLE
            binding.ibCallSwitchCam.visibility = View.VISIBLE
            binding.flAvatarZone.visibility = View.GONE
            binding.vCameraOverlay.visibility = View.VISIBLE
            if (CallSessionManager.isCamOn) {
                binding.cvLocalVideoCard.visibility = View.VISIBLE
                CallSessionManager.agora?.setupLocalVideo(binding.flLocalVideoContainer)
            }
            rebuildVideoGrid()
        } else {
            refreshVoiceParticipants()
        }
    }

    // ── Grid de video multi-participante ─────────────────────────────────
    private fun rebuildVideoGrid() {
        val uids = CallSessionManager.remoteUids.toList()
        binding.flRemoteVideoContainer.visibility =
            if (uids.isEmpty()) View.GONE else View.VISIBLE

        // Quitar celdas de usuarios que salieron
        val gone = videoCells.keys.filter { it !in uids }
        for (uid in gone) videoCells.remove(uid)

        videoGrid.removeAllViews()
        if (uids.isEmpty()) return

        // Distribución pensada para pantalla vertical:
        //  • 1 remoto  → pantalla completa
        //  • 2–3       → apilados (mitades/tercios horizontales, mejor para caras)
        //  • 4+        → cuadrícula de 2 columnas
        val columns = if (uids.size <= 3) 1 else 2
        val rows = uids.chunked(columns)
        for (rowUids in rows) {
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f
                )
            }
            for (uid in rowUids) {
                val cell = videoCells.getOrPut(uid) { createVideoCell(uid) }
                (cell.root.parent as? android.view.ViewGroup)?.removeView(cell.root)
                cell.root.layoutParams = LinearLayout.LayoutParams(
                    0, LinearLayout.LayoutParams.MATCH_PARENT, 1f
                )
                row.addView(cell.root)
                updateCellInfo(uid)
            }
            videoGrid.addView(row)
        }
    }

    private fun createVideoCell(uid: Int): VideoCell {
        val density = resources.displayMetrics.density
        val root = FrameLayout(this).apply { setBackgroundColor(cruceColor(R.color.negro)) }

        val videoContainer = FrameLayout(this).apply {
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT
            )
        }
        root.addView(videoContainer)

        // Overlay negro "X apagó su cámara" (fix del frame congelado)
        val camOffText = TextView(this).apply {
            setTextColor(cruceColor(R.color.blanco))
            textSize = 14f
            gravity = Gravity.CENTER
            setPadding(0, (8 * density).toInt(), 0, 0)
        }
        val camIcon = ImageView(this).apply {
            setImageResource(R.drawable.ic_videocam_off)
            imageTintList = ColorStateList.valueOf(cruceColor(R.color.blanco))
            layoutParams = LinearLayout.LayoutParams(
                (40 * density).toInt(), (40 * density).toInt()
            ).apply { gravity = Gravity.CENTER_HORIZONTAL }
        }
        val camOffOverlay = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setBackgroundColor(cruceColor(R.color.negro))
            visibility = View.GONE
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT
            )
            addView(camIcon)
            addView(camOffText)
        }
        root.addView(camOffOverlay)

        // Etiqueta inferior: nombre + badge de mic silenciado
        val nameLabel = TextView(this).apply {
            setTextColor(cruceColor(R.color.blanco))
            textSize = 12f
            setBackgroundResource(R.drawable.bg_call_chip)
            setPadding((10 * density).toInt(), (4 * density).toInt(), (10 * density).toInt(), (4 * density).toInt())
        }
        val micBadge = ImageView(this).apply {
            setImageResource(R.drawable.ic_mic_off)
            imageTintList = ColorStateList.valueOf(cruceColor(R.color.cruce_error))
            visibility = View.GONE
            layoutParams = LinearLayout.LayoutParams(
                (16 * density).toInt(), (16 * density).toInt()
            ).apply { marginStart = (6 * density).toInt(); gravity = Gravity.CENTER_VERTICAL }
        }
        val labelRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM or Gravity.START
            ).apply {
                marginStart = (10 * density).toInt()
                bottomMargin = (10 * density).toInt()
            }
            addView(nameLabel)
            addView(micBadge)
        }
        root.addView(labelRow)

        val cell = VideoCell(root, videoContainer, camOffOverlay, camOffText, nameLabel, micBadge)
        // Adjuntar el video remoto
        CallSessionManager.agora?.setupRemoteVideo(videoContainer, uid)
        return cell
    }

    private fun updateCellInfo(uid: Int) {
        val cell = videoCells[uid] ?: return
        val p = CallSessionManager.participantByAgoraUid(uid)
        // En 1:1 el único remoto ES el peer. En grupal, si todavía no se
        // resolvió el participante por su agoraUid, mostramos "Vecino" en vez
        // del nombre del peer 1:1 (lo que hacía que TODOS los recuadros
        // mostraran el mismo nombre). Al sincronizar calls/{id} se corrige solo.
        val name = p?.name
            ?: if (CallSessionManager.isGroupCall) "Vecino" else CallSessionManager.peerName
        cell.nameLabel.text = name
        cell.micBadge.visibility = if (p?.micMuted == true) View.VISIBLE else View.GONE
        if (p?.camOff == true) {
            cell.camOffText.text = "$name apagó su cámara"
            cell.videoContainer.removeAllViews() // sin SurfaceView: nada de frames congelados
            cell.camOffOverlay.visibility = View.VISIBLE
        } else {
            if (cell.camOffOverlay.visibility == View.VISIBLE) {
                cell.camOffOverlay.visibility = View.GONE
                CallSessionManager.agora?.setupRemoteVideo(cell.videoContainer, uid)
            }
        }
    }

    // ── Participantes en llamada grupal de voz ───────────────────────────
    private fun refreshVoiceParticipants() {
        if (CallSessionManager.isVideo) return
        val container = binding.llVoiceParticipants
        container.removeAllViews()
        if (!CallSessionManager.isGroupCall || CallSessionManager.participants.size <= 2) {
            container.visibility = View.GONE
            return
        }
        container.visibility = View.VISIBLE
        val me = FirebaseAuth.getInstance().currentUser?.uid
        for ((fbUid, p) in CallSessionManager.participants) {
            if (fbUid == me) continue
            container.addView(TextView(this).apply {
                text = if (p.micMuted) "🔇 ${p.name}" else "🎙 ${p.name}"
                setTextColor(cruceColor(R.color.blanco))
                textSize = 14f
                setBackgroundResource(R.drawable.bg_call_chip)
                val d = resources.displayMetrics.density
                setPadding((12 * d).toInt(), (6 * d).toInt(), (12 * d).toInt(), (6 * d).toInt())
                val lp = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT
                )
                lp.topMargin = (6 * d).toInt()
                layoutParams = lp
            })
        }
    }

    // ── Aviso transitorio (mute / cámara) ────────────────────────────────
    private fun showTransientNotice(text: String) {
        binding.tvRemoteStateNotice.text = text
        binding.tvRemoteStateNotice.visibility = View.VISIBLE
        noticeRunnable?.let { timerHandler.removeCallbacks(it) }
        noticeRunnable = Runnable {
            if (!isDestroyed) binding.tvRemoteStateNotice.visibility = View.GONE
        }
        timerHandler.postDelayed(noticeRunnable!!, 3000)
    }

    // ── Timer ────────────────────────────────────────────────────────────
    private fun startTimer() {
        stopTimer()
        timerRunnable = object : Runnable {
            override fun run() {
                val start = CallSessionManager.connectedAt
                if (start > 0) {
                    val secs = ((System.currentTimeMillis() - start) / 1000).toInt()
                    binding.tvCallStatus.text =
                        String.format(Locale.US, "%02d:%02d", secs / 60, secs % 60)
                }
                timerHandler.postDelayed(this, 1000)
            }
        }
        timerHandler.post(timerRunnable!!)
    }

    private fun stopTimer() {
        timerRunnable?.let { timerHandler.removeCallbacks(it) }
        timerRunnable = null
    }

    // ── Ripple ───────────────────────────────────────────────────────────
    private fun startRipple() {
        val anim1 = AlphaAnimation(0.1f, 0.45f).apply {
            duration = 1000
            repeatMode = Animation.REVERSE
            repeatCount = Animation.INFINITE
        }
        val anim2 = AlphaAnimation(0.05f, 0.25f).apply {
            duration = 1000
            startOffset = 350
            repeatMode = Animation.REVERSE
            repeatCount = Animation.INFINITE
        }
        binding.vCallRipple.startAnimation(anim1)
        binding.vCallRipple2.startAnimation(anim2)
    }

    private fun stopRipple() {
        binding.vCallRipple.clearAnimation()
        binding.vCallRipple2.clearAnimation()
        binding.vCallRipple.visibility = View.GONE
        binding.vCallRipple2.visibility = View.GONE
    }

    // ── Callbacks de CallSessionManager ──────────────────────────────────
    override fun onStateChanged(state: CallSessionManager.State, statusText: String) {
        if (isDestroyed || finishing) return
        binding.tvCallStatus.text = statusText
        renderState()
    }

    override fun onRemoteUserJoined(uid: Int) {
        if (isDestroyed || finishing) return
        if (CallSessionManager.isVideo) rebuildVideoGrid() else refreshVoiceParticipants()
    }

    override fun onRemoteUserLeft(uid: Int) {
        if (isDestroyed || finishing) return
        if (CallSessionManager.isVideo) {
            rebuildVideoGrid()
        } else {
            refreshVoiceParticipants()
        }
        CallSessionManager.participantByAgoraUid(uid)?.let {
            showTransientNotice("👋 ${it.name} salió de la llamada")
        }
    }

    override fun onParticipantsChanged() {
        if (isDestroyed || finishing) return
        if (CallSessionManager.isGroupCall) {
            binding.tvCallType.text =
                if (CallSessionManager.isVideo) "Videollamada grupal" else "Llamada grupal"
            // Nombre colectivo en grupales
            val me = FirebaseAuth.getInstance().currentUser?.uid
            val others = CallSessionManager.participants
                .filterKeys { it != me }.values.joinToString(", ") { it.name }
            if (others.isNotEmpty()) binding.tvCallPeerName.text = others
        }
        if (CallSessionManager.isVideo) {
            for (uid in videoCells.keys) updateCellInfo(uid)
        } else {
            refreshVoiceParticipants()
        }
    }

    override fun onRemoteAudioMuted(agoraUid: Int, name: String, muted: Boolean) {
        if (isDestroyed || finishing) return
        showTransientNotice(
            if (muted) "🔇 $name silenció su micrófono"
            else "🎙 $name activó su micrófono"
        )
        if (CallSessionManager.isVideo) updateCellInfo(agoraUid) else refreshVoiceParticipants()
    }

    override fun onRemoteVideoMuted(agoraUid: Int, name: String, muted: Boolean) {
        if (isDestroyed || finishing) return
        showTransientNotice(
            if (muted) "📷 $name apagó su cámara"
            else "📷 $name encendió su cámara"
        )
        if (CallSessionManager.isVideo) updateCellInfo(agoraUid)
    }

    override fun onCallFinished(reason: String) {
        if (isDestroyed || finishing) return
        finishing = true
        stopTimer()
        cancelAutoHide()
        // Asegurar que el estado final ("Llamada finalizada") sea visible.
        binding.llTopInfo.alpha = 1f
        binding.tvCallStatus.text = reason
        binding.llControlsPanel.visibility = View.GONE
        binding.llAcceptGroup.visibility = View.GONE
        timerHandler.postDelayed({ finish() }, 1200)
    }

    // ── Ciclo de vida ────────────────────────────────────────────────────
    override fun onResume() {
        super.onResume()
        if (CallSessionManager.state == CallSessionManager.State.IDLE && !finishing) {
            finish()
            return
        }
        CallSessionManager.uiListener = this
        renderState()
    }

    override fun onDestroy() {
        stopTimer()
        cancelAutoHide()
        noticeRunnable?.let { timerHandler.removeCallbacks(it) }
        if (CallSessionManager.uiListener === this) {
            CallSessionManager.uiListener = null
        }
        super.onDestroy()
        // OJO: NO se cuelga la llamada aquí — vive en CallSessionManager + CallService
    }
}
