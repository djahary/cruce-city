package com.cruceelmilagro.app.ui.chofer

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import com.cruceelmilagro.app.R
import com.cruceelmilagro.app.ui.MainActivity
import com.google.android.gms.location.*
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore

class ChoferLocationService : Service() {

    private lateinit var fusedLocationClient: FusedLocationProviderClient
    private var locationCallback: LocationCallback? = null
    
    private val db = FirebaseFirestore.getInstance()
    private val auth = FirebaseAuth.getInstance()
    
    private var driverName = "Chofer iTaxi"
    private var driverPlaca = ""

    /**
     * Vencimiento de la membresía de taxi (`users/{uid}.venceTaxi`). Spec 023: cada `set()` de posición debe llevar
     * `venceEl` con ese mismo valor (las reglas solo aceptan el guardado o el del perfil). Se mantiene al día escuchando el
     * perfil: si el admin aprueba un pago, el siguiente `set()` ya lleva el valor nuevo. Hasta que se lee no se transmite.
     */
    @Volatile private var venceEl: com.google.firebase.Timestamp? = null
    private var perfilRegistro: com.google.firebase.firestore.ListenerRegistration? = null

    override fun onCreate() {
        super.onCreate()
        fusedLocationClient = LocationServices.getFusedLocationProviderClient(this)
        
        // Cargar datos
        val uid = auth.currentUser?.uid
        if (uid != null) {
            perfilRegistro = db.collection("users").document(uid).addSnapshotListener { doc, _ ->
                if (doc != null && doc.exists()) {
                    driverName = doc.getString("nombre") ?: "Chofer iTaxi"
                    venceEl = doc.getTimestamp("venceTaxi") ?: com.google.firebase.Timestamp(java.util.Date(0))
                }
            }
            db.collection("solicitudes_chofer").document(uid).get().addOnSuccessListener { doc ->
                if (doc != null && doc.exists()) {
                    driverPlaca = doc.getString("placa") ?: "M2-1234"
                }
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val action = intent?.action
        if (action == ACTION_START) {
            startForegroundService()
        } else if (action == ACTION_STOP) {
            stopLocationService()
        }
        return START_STICKY
    }

    private fun startForegroundService() {
        isRunning = true
        val channelId = "itaxi_chofer_channel"
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                channelId,
                "iTaxi Conductor",
                NotificationManager.IMPORTANCE_LOW
            )
            manager.createNotificationChannel(channel)
        }

        val notificationIntent = Intent(this, MainActivity::class.java)
        val pendingIntent = PendingIntent.getActivity(
            this, 0, notificationIntent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val notification = NotificationCompat.Builder(this, channelId)
            .setContentTitle("iTaxi - Chofer en Línea 🛺")
            .setContentText("Transmitiendo tu ubicación en tiempo real para recibir viajes.")
            .setSmallIcon(R.drawable.ic_moto)
            .setContentIntent(pendingIntent)
            .setOngoing(true)
            .build()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(NOTIFICATION_ID, notification, android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION)
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
        startLocationUpdates()
    }

    private fun startLocationUpdates() {
        stopLocationUpdatesOnly()
        // Cada arranque: la primera escritura es set() y las siguientes update() (con respaldo; ver PlanEscrituraPosicion)
        val plan = PlanEscrituraPosicion()
        val filtro = FiltroPosicion.compartido.also { it.reiniciar() }   // 20 m o 15 s, nunca más de una vez cada 5 s (cuota de Spark); compartido con iTaxi

        val locationRequest = LocationRequest.Builder(Priority.PRIORITY_HIGH_ACCURACY, 5000)
            .setMinUpdateIntervalMillis(3000)
            .build()

        locationCallback = object : LocationCallback() {
            override fun onLocationResult(locationResult: LocationResult) {
                val location = locationResult.lastLocation ?: return
                val uid = auth.currentUser?.uid ?: return
                val vence = venceEl ?: return   // aún no se leyó el perfil
                if (!filtro.toca(location.latitude, location.longitude, System.currentTimeMillis())) return   // ni se movió ni toca el latido

                val data = PosicionChofer.campos(
                    vence, uid, driverName, driverPlaca,
                    location.latitude, location.longitude, System.currentTimeMillis()
                )
                // Spec 023 T1.8: primera escritura del arranque = set(); luego update() (sin lecturas extra en las reglas);
                // ante NOT_FOUND o PERMISSION_DENIED en un update(), UN set() de respaldo; si también falla, pausa
                val ref = db.collection("choferes_activos").document(uid)
                val modo = plan.elegir(System.currentTimeMillis())
                if (modo != null) filtro.registrar(location.latitude, location.longitude, System.currentTimeMillis())
                when (modo) {
                    ModoEscritura.SET -> ref.set(data).addOnCompleteListener { plan.terminoSet(it.isSuccessful, System.currentTimeMillis()) }
                    ModoEscritura.UPDATE -> ref.update(data).addOnFailureListener { e ->
                        if (plan.fallaUpdate(PosicionChofer.clasificar(e))) {
                            ref.set(data).addOnCompleteListener { plan.terminoRespaldo(it.isSuccessful, System.currentTimeMillis()) }
                        }
                    }
                    null -> Unit   // en pausa o esperando el set() anterior
                }
            }
        }

        try {
            fusedLocationClient.requestLocationUpdates(
                locationRequest,
                locationCallback!!,
                android.os.Looper.getMainLooper()
            )
        } catch (e: SecurityException) {
            e.printStackTrace()
        }
    }

    private fun stopLocationUpdatesOnly() {
        locationCallback?.let {
            fusedLocationClient.removeLocationUpdates(it)
            locationCallback = null
        }
    }

    private fun stopLocationService() {
        isRunning = false
        stopLocationUpdatesOnly()
        val uid = auth.currentUser?.uid
        if (uid != null) {
            db.collection("choferes_activos").document(uid).delete()
        }
        stopForeground(true)
        stopSelf()
    }

    override fun onDestroy() {
        perfilRegistro?.remove()
        isRunning = false
        stopLocationUpdatesOnly()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        var isRunning = false
        const val NOTIFICATION_ID = 888
        const val ACTION_START = "START_LOCATION_SERVICE"
        const val ACTION_STOP = "STOP_LOCATION_SERVICE"
    }
}
