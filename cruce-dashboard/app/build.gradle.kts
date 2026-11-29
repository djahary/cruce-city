import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
}

// Configuración de Firebase: sale de local.properties (ignorado por git), nunca del código (spec 008 / 015).
// Si falta alguna clave la app compila, pero CruceApp se detiene al abrir con un mensaje claro.
val localProps = Properties().apply {
    val f = rootProject.file("local.properties")
    if (f.exists()) f.inputStream().use { load(it) }
}
fun localProp(name: String): String = (localProps.getProperty(name) ?: "").trim()
fun String.asBuildConfig(): String = "\"" + replace("\\", "\\\\").replace("\"", "\\\"") + "\""

android {
    namespace = "com.mypk2.myapplication"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.mypk2.myapplication"
        minSdk = 26 // Nunito variable: los pesos de Compose exigen API 26 (decisión 0008)
        targetSdk = 36
        versionCode = 1
        versionName = "1.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"

        buildConfigField("String", "FIREBASE_PROJECT_ID", localProp("firebase.projectId").asBuildConfig())
        buildConfigField("String", "FIREBASE_APPLICATION_ID", localProp("firebase.applicationId").asBuildConfig())
        buildConfigField("String", "FIREBASE_API_KEY", localProp("firebase.apiKey").asBuildConfig())
        buildConfigField("String", "FIREBASE_STORAGE_BUCKET", localProp("firebase.storageBucket").asBuildConfig())
        buildConfigField("String", "FIREBASE_GCM_SENDER_ID", localProp("firebase.gcmSenderId").asBuildConfig())
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
    kotlinOptions {
        jvmTarget = "11"
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.activity.compose)

    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.ui)
    implementation(libs.androidx.ui.graphics)
    implementation(libs.androidx.ui.tooling.preview)
    implementation(libs.androidx.material3)
    implementation(libs.androidx.material.icons.extended)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.coil.compose)

    implementation(platform(libs.firebase.bom))
    implementation(libs.firebase.firestore)
    implementation(libs.firebase.auth)

    debugImplementation(libs.androidx.ui.tooling)

    testImplementation(libs.junit)
    androidTestImplementation(libs.ext.junit)
    androidTestImplementation(libs.espresso.core)
}
