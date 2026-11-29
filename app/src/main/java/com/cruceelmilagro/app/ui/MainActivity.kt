package com.cruceelmilagro.app.ui

import com.cruceelmilagro.app.utils.limitarAnchoContenido
import com.cruceelmilagro.app.utils.respetarBarrasDelSistema

import android.content.Intent
import android.os.Bundle
import android.view.View
import androidx.appcompat.app.AppCompatActivity
import androidx.navigation.fragment.NavHostFragment
import androidx.navigation.ui.setupWithNavController
import com.cruceelmilagro.app.R
import com.cruceelmilagro.app.databinding.ActivityMainBinding
import com.cruceelmilagro.app.ui.auth.LoginActivity
import com.cruceelmilagro.app.ui.auth.PerfilInicialActivity
import com.cruceelmilagro.app.data.auth.DecisionPerfil
import com.google.firebase.auth.FirebaseAuth
import dagger.hilt.android.AndroidEntryPoint
import android.os.Build
import androidx.activity.result.contract.ActivityResultContracts
import android.util.Log
import androidx.core.content.ContextCompat
import android.content.pm.PackageManager
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.messaging.FirebaseMessaging
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import android.content.Context
import com.cruceelmilagro.app.ui.home.PopupPromoDialogFragment
import javax.inject.Inject
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch
import com.cruceelmilagro.app.ui.chat.ChatModel
import androidx.activity.viewModels
import android.widget.Toast
import com.cruceelmilagro.app.data.actualizacion.Oferta
import com.cruceelmilagro.app.ui.actualizacion.ActualizacionDialogFragment
import com.cruceelmilagro.app.ui.actualizacion.ActualizacionViewModel

@AndroidEntryPoint
class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding
    
    @Inject
    lateinit var auth: FirebaseAuth
    @Inject
    lateinit var db: FirebaseFirestore
    @Inject
    lateinit var notificationsRepository: com.cruceelmilagro.app.ui.notifications.NotificationsRepository

    private val actualizacion: ActualizacionViewModel by viewModels()

    /** Alto de la barra de navegación del sistema (bordes a pantalla completa, T9): se deja libre abajo cuando no hay barra inferior de la app. */
    private var insetInferior = 0
    private var tecladoAbierto = false

    private var globalMuroCount = 0
    private var globalSocialCount = 0
    private var globalUnreadChatsCount = 0

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Verificar sesión activa al iniciar
        if (auth.currentUser == null) {
            startActivity(Intent(this, LoginActivity::class.java))
            finish()
            return
        }
        
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)
        limitarAnchoContenido()
        respetarBarrasDelSistema(rellenarAbajo = false) { i, teclado -> insetInferior = i.bottom; tecladoAbierto = teclado; ajustarRellenoInferior() }

        setupNavigation()
        askNotificationPermission()
        fetchAndStoreFCMToken()
        checkAndShowPromoPopup()
        // Avisos de vencimiento de la membresía (7 y 3 días) al abrir la app; además hay una comprobación diaria en segundo plano
        lifecycleScope.launch {
            com.cruceelmilagro.app.data.membresia.MembresiaAvisos.comprobar(db, auth)
        }
        iniciarActualizacion()
        setupGlobalCallListener(auth.currentUser!!.uid)
        watchSuspension(auth.currentUser!!.uid)

        lifecycleScope.launch {
            notificationsRepository.notifications.collect { notifications ->
                val currentUid = auth.currentUser?.uid
                if (currentUid != null) {
                    val muroCount = notifications.count { !it.leida && it.tipo == "comunidad" && !it.titulo.contains("Amistad", ignoreCase = true) && !it.descripcion.contains("amistad", ignoreCase = true) }
                    val socialCount = notifications.count { !it.leida && it.tipo == "comunidad" && (it.titulo.contains("Amistad", ignoreCase = true) || it.descripcion.contains("amistad", ignoreCase = true)) }
                    globalMuroCount = muroCount
                    globalSocialCount = socialCount
                    updateGlobalBottomBadge()
                }
            }
        }
        
        // Deep-link de notificaciones (con reintento hasta que el NavHost esté
        // listo: imprescindible para arranque en frío con la app cerrada).
        routeFromNotification(intent)
        mostrarBienvenidaDeRomeoSiToca()
    }

    /** Perfil inicial recién creado: Romeo celebra en un diálogo breve, una sola vez (0031). */
    private fun mostrarBienvenidaDeRomeoSiToca() {
        val uid = auth.currentUser?.uid ?: return
        val prefs = getSharedPreferences("romeo_prefs", MODE_PRIVATE)
        if (prefs.getString("bienvenida_pendiente", null) != uid) return
        prefs.edit().remove("bienvenida_pendiente").apply()
        binding.root.post {
            if (!isFinishing && !isDestroyed) {
                com.cruceelmilagro.app.ui.components.RomeoDialogo.exito(this, R.string.romeo_bienvenida_titulo, R.string.romeo_bienvenida_mensaje, R.string.romeo_bienvenida_boton)
            }
        }
    }

    /**
     * Ruteo único para CUALQUIER notificación (push de FCM o toque local).
     * Lee `tipo` (o las claves concretas) y abre la pantalla correspondiente.
     */
    private fun routeFromNotification(intent: Intent?, attempt: Int = 0) {
        if (intent == null) return
        val nav = (supportFragmentManager.findFragmentById(R.id.nav_host_fragment) as? NavHostFragment)
            ?.navController

        // En arranque en frío la navegación tarda un instante en quedar lista.
        // Reintentamos (hasta ~2s) en vez de rendirnos y quedarnos en Inicio.
        if (nav == null || nav.currentDestination == null) {
            if (attempt < 15) {
                binding.root.postDelayed({ routeFromNotification(intent, attempt + 1) }, 150)
            }
            return
        }

        val tipo = intent.getStringExtra("tipo") ?: intent.getStringExtra("type")
        val openChatId = intent.getStringExtra("openChatId") ?: intent.getStringExtra("chatId")
        val obraId = intent.getStringExtra("obraId")
        // La pantalla de noticia espera el argumento "idNoticia".
        val noticiaId = intent.getStringExtra("idNoticia") ?: intent.getStringExtra("noticiaId")

        try {
            when {
                openChatId != null && (tipo == null || tipo == "chat") -> {
                    val peerUid = intent.getStringExtra("openPeerUid")
                        ?: intent.getStringExtra("peerUid") ?: return
                    val peerName = intent.getStringExtra("openPeerName")
                        ?: intent.getStringExtra("peerName") ?: "Vecino"
                    val isSocial = openChatId.endsWith("_social")
                    val bundle = Bundle().apply {
                        putString("chatId", openChatId)
                        putString("peerUid", peerUid)
                        putString("peerName", peerName)
                        if (isSocial) putBoolean("isSocialChat", true)
                        if (openChatId.endsWith("_store")) putBoolean("isStoreChat", true)
                    }
                    // Los chats sociales (Mensajes Vecinales) tienen su propia pantalla.
                    nav.navigate(
                        if (isSocial) R.id.socialChatFragment else R.id.chatFragment,
                        bundle
                    )
                }
                obraId != null || tipo == "obra" ->
                    if (obraId != null) nav.navigate(R.id.obraDetalleFragment,
                        Bundle().apply { putString("obraId", obraId) })
                    else nav.navigate(R.id.obrasFragment)
                noticiaId != null || tipo == "noticia" ->
                    if (noticiaId != null) nav.navigate(R.id.noticiaDetalleFragment,
                        Bundle().apply { putString("idNoticia", noticiaId) })
                    else nav.navigate(R.id.notificacionesFragment)
                // Chat sin id concreto (notificación antigua): al menos a la bandeja.
                tipo == "chat" -> nav.navigate(R.id.chatListFragment)
                tipo == "vendedor" -> nav.navigate(R.id.vendedorPanelFragment)
                tipo == "chofer" -> nav.navigate(R.id.choferPanelFragment)
                tipo == "viaje" -> nav.navigate(R.id.iTaxiMapFragment)
                // Amistad, comunidad, global, llamada o cualquier otro:
                // a la bandeja de notificaciones (siempre lleva a algo útil).
                // La llamada entrante, si sigue sonando, la abre IncomingCallWatcher.
                tipo == "amistad" || tipo == "comunidad" ||
                    tipo == "global" || tipo == "llamada" || tipo == "publicidad" ->
                    nav.navigate(R.id.notificacionesFragment)
                else -> { /* sin destino: se queda en Inicio */ }
            }
        } catch (e: Exception) {
            Log.e("MainActivity", "Deep link de notificación falló (tipo=$tipo)", e)
        }
    }

    override fun onNewIntent(intent: Intent?) {
        super.onNewIntent(intent)
        intent?.let {
            setIntent(it)
            routeFromNotification(it)
        }
    }

    private val requestPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { isGranted: Boolean ->
        if (isGranted) {
            Log.d("FCM", "Permission granted")
        } else {
            Log.d("FCM", "Permission denied")
        }
    }

    private fun askNotificationPermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (ContextCompat.checkSelfPermission(this, android.Manifest.permission.POST_NOTIFICATIONS) ==
                PackageManager.PERMISSION_GRANTED
            ) {
                // FCM can post notifications
            } else {
                requestPermissionLauncher.launch(android.Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }

    private fun fetchAndStoreFCMToken() {
        auth.currentUser?.uid?.let { uid ->
            FirebaseMessaging.getInstance().token.addOnCompleteListener { task ->
                if (!task.isSuccessful) {
                    return@addOnCompleteListener
                }
                val token = task.result
                // Spec 028 D0.1: fuera del perfil público, en users/{uid}/dispositivo/fcm ({fcmToken, actualizadoEn})
                com.cruceelmilagro.app.fcm.TokenDispositivo.guardar(token, auth, db)
            }
            
            // Suscribir al tema general para recibir noticias y obras públicas
            FirebaseMessaging.getInstance().subscribeToTopic("all_users")
                .addOnCompleteListener { task ->
                    if (task.isSuccessful) {
                        Log.d("FCM", "Subscribed to all_users topic")
                    }
                }
        }
    }

    private fun checkAndShowPromoPopup() {
        val prefs = getSharedPreferences("CruceCityPrefs", Context.MODE_PRIVATE)
        val lastShownDate = prefs.getString("LAST_PROMO_DATE", "")
        
        val sdf = SimpleDateFormat("yyyy-MM-dd", Locale.getDefault())
        val todayDate = sdf.format(Date())

        if (lastShownDate != todayDate) {
            // Verificar si hay promos activas en Firestore (Mock por ahora o llamada real)
            db.collection("store").document("metadata").collection("promociones_popup")
                .whereEqualTo("activa", true)
                .get()
                .addOnSuccessListener { snapshot ->
                    if (!snapshot.isEmpty) {
                        val imageUrls = snapshot.documents.mapNotNull { it.getString("imagenUrl") }
                        
                        // Sin imágenes no se muestra nada (antes se usaba una de stock «de demostración»)
                        if (imageUrls.isEmpty()) return@addOnSuccessListener
                        val finalUrls = imageUrls

                        val dialog = PopupPromoDialogFragment(finalUrls)
                        dialog.show(supportFragmentManager, "PromoPopup")

                        prefs.edit().putString("LAST_PROMO_DATE", todayDate).apply()
                    }
                }
        }
    }

    private fun setupNavigation() {
        val navHostFragment = supportFragmentManager.findFragmentById(R.id.nav_host_fragment) as NavHostFragment
        val navController = navHostFragment.navController

        // Conecta el BottomNavigationView con el NavController (Manejo de back stack correcto)
        binding.bottomNavigation.setupWithNavController(navController)



        // Ocultar bottom nav en pantallas secundarias
        navController.addOnDestinationChangedListener { _, destination, _ ->
            when (destination.id) {
                R.id.homeFragment,
                R.id.tiendaFragment,
                R.id.comunidadFragment,
                R.id.perfilFragment -> {
                    binding.bottomNavigation.visibility = View.VISIBLE
                }
                else -> {
                    binding.bottomNavigation.visibility = View.GONE
                }
            }
            ajustarRellenoInferior()
        }
    }

    private fun ajustarRellenoInferior() {
        val abajo = if (binding.bottomNavigation.visibility == View.VISIBLE || tecladoAbierto) 0 else insetInferior
        binding.navHostFragment.setPadding(0, 0, 0, abajo)
    }

    override fun onResume() {
        super.onResume()
        updateOnlineStatus(true)
        actualizacion.alVolverDeAjustes()
        // Obligatoria guardada: relee en cada vuelta a primer plano (si hay red) y sigue bloqueando hasta que el servidor diga lo contrario
        actualizacion.comprobarAlAbrir()
        val o = actualizacion.oferta.value
        if (o.oferta == Oferta.OBLIGATORIA && o.info != null) mostrarActualizacion(o.oferta, o.info)
    }

    // ───────────── Actualización propia (spec 024) ─────────────
    private fun iniciarActualizacion() {
        actualizacion.versionRecienActualizada()?.let {
            Toast.makeText(this, getString(R.string.actualizacion_actualizada, it), Toast.LENGTH_LONG).show()
        }
        actualizacion.comprobarAlAbrir()
        lifecycleScope.launch {
            actualizacion.oferta.collect { o ->
                ActualizacionDialogFragment.sincronizar(supportFragmentManager, actualizacion, o.oferta, o.info)
            }
        }
    }

    private fun mostrarActualizacion(oferta: Oferta, info: com.cruceelmilagro.app.data.actualizacion.InfoVersion) {
        ActualizacionDialogFragment.sincronizar(supportFragmentManager, actualizacion, oferta, info)
    }

    override fun onPause() {
        super.onPause()
        updateOnlineStatus(false)
    }

    private fun updateOnlineStatus(isOnline: Boolean) {
        val uid = auth.currentUser?.uid ?: return
        db.collection("users").document(uid)
            .update(
                mapOf(
                    "online" to isOnline,
                    "lastActive" to System.currentTimeMillis()
                )
            )
    }

    private var globalCallListener: com.google.firebase.firestore.ListenerRegistration? = null
    private var suspensionListener: com.google.firebase.firestore.ListenerRegistration? = null
    private var redirigiendoSuspension = false

    /**
     * Escucha en tiempo real el documento del usuario. Si el administrador marca
     * `suspendido = true`, expulsa al usuario a la pantalla de cuenta suspendida
     * (tanto al abrir la app como si lo suspenden mientras la usa).
     */
    private fun watchSuspension(uid: String) {
        suspensionListener?.remove()
        // MetadataChanges.INCLUDE (D4.2): la puerta solo decide con lo confirmado por el servidor; si el servidor devuelve lo mismo que la
        // caché, Firestore no emite una segunda lectura y la puerta (baja pendiente, cuenta suspendida, perfil ausente) nunca decidía.
        // Con este modo llega el aviso de que la lectura ya no es de caché. No cuesta lecturas: es la misma escucha.
        suspensionListener = db.collection("users").document(uid)
            .addSnapshotListener(com.google.firebase.firestore.MetadataChanges.INCLUDE) { doc, _ ->
                if (doc == null) return@addSnapshotListener
                // IMPORTANTE: solo decidir con datos confirmados por el servidor.
                // La primera emisión suele venir de la caché local (que puede tener
                // un valor viejo de "suspendido"), lo que provocaba bloquear cuentas
                // ya reactivadas. Ignoramos las lecturas de caché.
                if (doc.metadata.isFromCache) return@addSnapshotListener

                // Puerta de la 026: con sesión pero SIN perfil en el servidor no se entra a la app: a completar el perfil
                // (sin lecturas nuevas: es esta misma escucha; la caché no decide, solo el servidor)
                if (DecisionPerfil.de(doc.exists(), vieneDeCache = false) == DecisionPerfil.COMPLETAR_PERFIL && !redirigiendoSuspension && !com.cruceelmilagro.app.data.baja.BajaEnCurso.puertaEnPausa) {
                    redirigiendoSuspension = true
                    suspensionListener?.remove()
                    startActivity(
                        Intent(this, PerfilInicialActivity::class.java)
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
                    )
                    finish()
                    return@addSnapshotListener
                }

                // Spec 028: con la marca `enBaja` la app no entra a la normal: abre «Eliminar mi cuenta», que reanuda la baja en la fase pendiente
                // (la marca prueba que la persona lo pidió). Una cuenta suspendida no puede estar de baja sola: se atiende abajo.
                if (doc.get("enBaja") != null && doc.getBoolean("suspendido") != true && !redirigiendoSuspension && !com.cruceelmilagro.app.data.baja.BajaEnCurso.puertaEnPausa) {
                    redirigiendoSuspension = true
                    suspensionListener?.remove()
                    startActivity(
                        Intent(this, com.cruceelmilagro.app.ui.baja.EliminarCuentaActivity::class.java)
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
                    )
                    finish()
                    return@addSnapshotListener
                }

                if (doc.getBoolean("suspendido") == true && !redirigiendoSuspension) {
                    redirigiendoSuspension = true
                    val motivo = doc.getString("motivoSuspension") ?: ""
                    suspensionListener?.remove()
                    startActivity(
                        Intent(this, CuentaSuspendidaActivity::class.java)
                            .putExtra("motivo", motivo)
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
                    )
                    finish()
                }
            }
    }


    fun updateBottomNavigationBadge(count: Int) {
        try {
            val badge = binding.bottomNavigation.getOrCreateBadge(R.id.comunidadFragment)
            badge.number = count
            badge.isVisible = count > 0
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    private fun updateGlobalBottomBadge() {
        val total = globalMuroCount + globalSocialCount + globalUnreadChatsCount
        updateBottomNavigationBadge(total)
    }

    private fun setupGlobalCallListener(currentUid: String) {
        globalCallListener?.remove()
        globalCallListener = db.collection("chats")
            .whereArrayContains("participants", currentUid)
            .addSnapshotListener { snapshot, error ->
                if (error != null || snapshot == null) return@addSnapshotListener
                
                // Nota: las llamadas entrantes ya NO se manejan aquí.
                // IncomingCallWatcher (a nivel de Application) las detecta
                // incluso con la app en segundo plano.
                var unreadChatsCount = 0
                for (doc in snapshot.documents) {
                    val chat = doc.toObject(ChatModel::class.java)
                    if (chat != null) {
                        val isStore = (doc.id.endsWith("_store") || 
                                      chat.isStoreChat ||
                                      chat.lastMessage.lowercase().contains("pedido") ||
                                      chat.lastMessage.contains("🛒")) && !doc.id.endsWith("_social")
                        if (!isStore) {
                            val lastSeen = doc.getBoolean("lastMessageSeen") ?: true
                            val senderId = doc.getString("lastMessageSenderId") ?: ""
                            if (!lastSeen && senderId != currentUid) {
                                unreadChatsCount++
                            }
                        }
                    }
                }
                
                globalUnreadChatsCount = unreadChatsCount
                updateGlobalBottomBadge()
            }
    }


    override fun onDestroy() {
        globalCallListener?.remove()
        globalCallListener = null
        suspensionListener?.remove()
        suspensionListener = null
        super.onDestroy()
    }
}
