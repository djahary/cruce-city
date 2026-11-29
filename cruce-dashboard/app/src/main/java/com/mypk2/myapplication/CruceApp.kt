package com.mypk2.myapplication

import android.app.Application
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions
import com.mypk2.myapplication.ui.theme.ThemeSettings

/**
 * Inicializa Firebase apuntando al MISMO proyecto que usan el panel web y la app de vecinos.
 * No se necesita google-services.json: la configuración se arma con FirebaseOptions.
 *
 * Los valores NO están en el código: salen de `cruce-dashboard/local.properties` (ignorado por git)
 * a través de BuildConfig. Copia `local.properties.example` y rellénalo (ver README_APP_MOVIL.md).
 */
class CruceApp : Application() {
    override fun onCreate() {
        super.onCreate()
        ThemeSettings.init(this)

        val faltan = listOf(
            "firebase.projectId" to BuildConfig.FIREBASE_PROJECT_ID,
            "firebase.applicationId" to BuildConfig.FIREBASE_APPLICATION_ID,
            "firebase.apiKey" to BuildConfig.FIREBASE_API_KEY,
            "firebase.storageBucket" to BuildConfig.FIREBASE_STORAGE_BUCKET,
            "firebase.gcmSenderId" to BuildConfig.FIREBASE_GCM_SENDER_ID,
        ).filter { it.second.isBlank() }.map { it.first }
        check(faltan.isEmpty()) {
            "Falta la configuración de Firebase en cruce-dashboard/local.properties: ${faltan.joinToString()}. " +
                "Copia local.properties.example como local.properties, rellénalo y vuelve a compilar " +
                "(guía en README_APP_MOVIL.md)."
        }

        if (FirebaseApp.getApps(this).isEmpty()) {
            val options = FirebaseOptions.Builder()
                .setProjectId(BuildConfig.FIREBASE_PROJECT_ID)
                .setApplicationId(BuildConfig.FIREBASE_APPLICATION_ID)
                .setApiKey(BuildConfig.FIREBASE_API_KEY)
                .setStorageBucket(BuildConfig.FIREBASE_STORAGE_BUCKET)
                .setGcmSenderId(BuildConfig.FIREBASE_GCM_SENDER_ID)
                .build()
            FirebaseApp.initializeApp(this, options)
        }
        // Solo hace algo en debug y con files/usar_emuladores.txt (spec 018 B0); en release es una versión vacía.
        DebugEmuladores.aplicar(this)
    }
}
