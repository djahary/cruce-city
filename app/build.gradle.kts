import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("kotlin-kapt")
    id("com.google.dagger.hilt.android")
    id("com.google.gms.google-services")
    id("androidx.navigation.safeargs.kotlin")
}

// ---- Datos de firma de release (spec 009, S3) ----
val keystoreProps = Properties().apply {
    val file = rootProject.file("keystore.properties")
    if (file.exists()) file.inputStream().use { load(it) }
}

fun signingValue(propKey: String, envKey: String): String? =
    (keystoreProps.getProperty(propKey) ?: System.getenv(envKey))?.trim()?.takeIf { it.isNotEmpty() }

val releaseSigningReady: Boolean =
    signingValue("storeFile", "CRUCE_STORE_FILE") != null &&
        signingValue("storePassword", "CRUCE_STORE_PASSWORD") != null &&
        signingValue("keyAlias", "CRUCE_KEY_ALIAS") != null &&
        signingValue("keyPassword", "CRUCE_KEY_PASSWORD") != null

// Un build de release sin datos de firma falla con un mensaje claro (debug no se ve afectado).
gradle.taskGraph.whenReady {
    val pideRelease = allTasks.any {
        it.project == project && it.name.contains("Release") &&
            (it.name.startsWith("assemble") || it.name.startsWith("bundle"))
    }
    if (pideRelease && !releaseSigningReady) {
        throw GradleException(
            "Faltan los datos de firma de release. Copia keystore.properties.example a " +
                "keystore.properties (raÃƒÂ­z del proyecto) y complÃƒÂ©talo, o define CRUCE_STORE_FILE, " +
                "CRUCE_STORE_PASSWORD, CRUCE_KEY_ALIAS y CRUCE_KEY_PASSWORD. " +
                "El build debug no necesita estos datos."
        )
    }
}

// ---- Llamadas (spec 013): Agora en pausa ----
// Interruptor maestro. En false la app no ofrece llamadas ni videollamadas: sin botones, sin escucha de
// llamadas entrantes y con CallActivity/CallService/CallActionReceiver deshabilitados en el manifiesto.
// El SDK y el cÃƒÂ³digo de integraciÃƒÂ³n se conservan. Para reactivar: ponerlo en true, definir `agora.appId`
// en local.properties (o AGORA_APP_ID), restituir los permisos de llamada (ver bitÃƒÂ¡cora, spec 013) y
// generar el token en una Cloud Function (diseÃƒÂ±o en spec 009 Ã‚Â§4). Nunca poner el App Certificate en el cliente.
val featureLlamadas = false

val localProps = Properties().apply {
    val file = rootProject.file("local.properties")
    if (file.exists()) file.inputStream().use { load(it) }
}
val agoraAppId: String =
    (localProps.getProperty("agora.appId") ?: System.getenv("AGORA_APP_ID") ?: "").trim()

android {
    namespace = "com.cruceelmilagro.app"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.cruceelmilagro.app"
        minSdk = 26
        targetSdk = 36
        // Spec 024: esquema AAMMDDNN (p. ej. 26112501), siempre creciente. Lo fija `publicar-version` con
        // -Pcruce.versionCode=26112501 -Pcruce.versionName=1.1 ; sin esas propiedades el build conserva 1 / "1.0".
        versionCode = (project.findProperty("cruce.versionCode") as String?)?.toIntOrNull() ?: 1
        versionName = (project.findProperty("cruce.versionName") as String?) ?: "1.0"

        buildConfigField("boolean", "FEATURE_LLAMADAS", featureLlamadas.toString())
        buildConfigField("String", "AGORA_APP_ID", "\"$agoraAppId\"")
        manifestPlaceholders["callsEnabled"] = featureLlamadas.toString()

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    // Firma de release (spec 009, S3): los datos salen de `keystore.properties` (raÃƒÂ­z del proyecto,
    // ignorado por git; ver keystore.properties.example) o de variables de entorno. Nunca del cÃƒÂ³digo.
    signingConfigs {
        create("release") {
            if (releaseSigningReady) {
                storeFile = rootProject.file(signingValue("storeFile", "CRUCE_STORE_FILE")!!)
                storePassword = signingValue("storePassword", "CRUCE_STORE_PASSWORD")
                keyAlias = signingValue("keyAlias", "CRUCE_KEY_ALIAS")
                keyPassword = signingValue("keyPassword", "CRUCE_KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            if (releaseSigningReady) {
                signingConfig = signingConfigs.getByName("release")
            }
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
        // Variante SOLO de pruebas (no se publica): el MISMO R8 y las MISMAS reglas que el release, pero con la firma de debug, depurable y con las
        // clases de `src/debug` (el redireccionador a los emuladores y el ingreso de pruebas). Sirve para probar en el AVD lo que hace R8 sin tocar
        // producción: el cierre del chat de la 1.0 y la 1.0.1 solo pasaba en la release (decisión 0033).
        //   .\gradlew.bat assemblePruebaR8   ->   app/build/outputs/apk/pruebaR8/app-pruebaR8.apk
        create("pruebaR8") {
            initWith(getByName("release"))
            isDebuggable = true
            signingConfig = signingConfigs.getByName("debug")
            matchingFallbacks += listOf("release")
        }
    }
    sourceSets {
        getByName("pruebaR8") {
            java.srcDir("src/debug/java")
            res.srcDir("src/debug/res")
            manifest.srcFile("src/debug/AndroidManifest.xml")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }
    buildFeatures {
        viewBinding = true
        buildConfig = true
    }
}

dependencies {
    // Core & Material 3
    implementation("androidx.core:core-ktx:1.12.0")
    implementation("androidx.appcompat:appcompat:1.6.1")
    implementation("com.google.android.material:material:1.11.0")
    implementation("androidx.constraintlayout:constraintlayout:2.1.4")
    implementation("androidx.swiperefreshlayout:swiperefreshlayout:1.1.0")

    // Firebase
    implementation("com.google.firebase:firebase-auth:22.3.1")
    implementation("com.google.firebase:firebase-firestore:24.10.1")
    implementation("com.google.firebase:firebase-storage:20.3.0")
    implementation("com.google.firebase:firebase-messaging:23.4.0")
    // Ingreso con Google (spec 026): Credential Manager. La 1.3 pide compileSdk 35 (no se sube); googleid 1.1.1 es la vigente compatible.
    implementation("androidx.credentials:credentials:1.2.2")
    implementation("androidx.credentials:credentials-play-services-auth:1.2.2")
    implementation("com.google.android.libraries.identity.googleid:googleid:1.1.1")

    // Navigation Component 2.7.x
    val nav_version = "2.7.7"
    implementation("androidx.navigation:navigation-fragment-ktx:$nav_version")
    implementation("androidx.navigation:navigation-ui-ktx:$nav_version")

    // Glide 4.x
    implementation("com.github.bumptech.glide:glide:4.16.0")
    kapt("com.github.bumptech.glide:compiler:4.16.0")

    // Recorte manual de imÃƒÂ¡genes (publicidad)
    implementation("com.vanniktech:android-image-cropper:4.5.0")

    // Google Maps & Location
    implementation("com.google.android.gms:play-services-maps:18.2.0")
    implementation("com.google.android.gms:play-services-location:21.1.0")

    // OsmDroid for completely free maps
    implementation("org.osmdroid:osmdroid-android:6.1.18")

    // Hilt
    implementation("com.google.dagger:hilt-android:2.48")
    kapt("com.google.dagger:hilt-compiler:2.48")

    // Coroutines
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.7.3")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-core:1.7.3")

    // Comprobación diaria de avisos de membresía (spec 023 T3.2)
    implementation("androidx.work:work-runtime-ktx:2.9.0")

    // SDK de Agora (full-sdk) FUERA del APK desde la spec 012 / decisión 0016: pesaba ≈ 238 MB de bibliotecas nativas.
    // El código se conserva en app/src/agora/; para reactivarlo ver app/src/agora/LEEME.md.

    // Pruebas unitarias JVM (spec 004 T4.0: dato del día)
    testImplementation("junit:junit:4.13.2")
}
