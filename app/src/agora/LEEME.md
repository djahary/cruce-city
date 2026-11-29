# Llamadas con Agora: código conservado, fuera del APK

Desde la **spec 012 / decisión 0016** la librería de Agora (`io.agora.rtc:full-sdk`) **no va en el APK**: sus bibliotecas nativas
pesaban ≈ 238 MB de los 245 MB del release. El código de integración **se conserva aquí** para cuando se reactiven las llamadas.

Este directorio **no se compila** (no hay ninguna variante ni *flavor* llamado `agora`): Gradle lo ignora. Mientras tanto la app usa
`MotorLlamadas` (`app/src/main/.../ui/chat/MotorLlamadas.kt`) con la implementación vacía `MotorLlamadasVacio`, elegida en
`FabricaMotorLlamadas.crear()`.

## Contenido
- `java/com/cruceelmilagro/app/ui/chat/AgoraCallManager.kt` — implementa `MotorLlamadas` con `RtcEngine`.
- La Cloud Function **`getAgoraToken`** (carpeta `functions/`, dormida) y sus pruebas **no se tocaron**.
- El resto de la interfaz de llamadas (`ui/call/`) sigue en `app/src/main`; solo usa la interfaz, no la librería.

## Cómo reactivar (en este orden)
1. **Regenerar el App Certificate** en la consola de Agora (el anterior estuvo en el código y en el respaldo, bitácora de la spec 013).
   **Nunca** pongas el certificado en el cliente: vive solo en los secretos de la Function `getAgoraToken`, que entrega el token al canal.
2. **Dependencia:** en `app/build.gradle.kts`, dentro de `dependencies { … }`, añade
   `implementation("io.agora.rtc:full-sdk:4.3.2")`.
   **Antes de publicar, mide el peso:** sin filtro son ≈ 238 MB (4 arquitecturas). Con `ndk { abiFilters += "arm64-v8a" }` en
   `defaultConfig` (o un APK por arquitectura) quedan ≈ 79 MB (medición del 2026-11-25, bitácora «peso del APK»).
3. **Reglas de ProGuard/R8** (el release está minificado): en `app/proguard-rules.pro` añade
   `-keep class io.agora.**{*;}` y `-dontwarn io.agora.**`.
4. **Mover la clase:** `app/src/agora/java/com/cruceelmilagro/app/ui/chat/AgoraCallManager.kt` →
   `app/src/main/java/com/cruceelmilagro/app/ui/chat/AgoraCallManager.kt`.
5. **Conectar el motor:** en `FabricaMotorLlamadas.crear()` devuelve `AgoraCallManager(context)` en lugar de `MotorLlamadasVacio(context)`,
   y asigna `tokenProvider` para pedir el token a `getAgoraToken` (hoy devuelve vacío).
6. **Interruptor y App ID:** `featureLlamadas = true` en `app/build.gradle.kts`; `agora.appId=…` en `local.properties` (o la variable
   de entorno `AGORA_APP_ID`). `BuildConfig.AGORA_APP_ID` y `FEATURE_LLAMADAS` se mantienen.
7. **Permisos:** `CAMERA` y `RECORD_AUDIO` ya están. Restituye los retirados por la spec 013 (bitácora del 2026-11-22):
   `FOREGROUND_SERVICE_MICROPHONE`, `FOREGROUND_SERVICE_CAMERA`, `USE_FULL_SCREEN_INTENT`, `MODIFY_AUDIO_SETTINGS`, `BLUETOOTH`,
   `BLUETOOTH_CONNECT` (`WAKE_LOCK` lo traen las librerías de Firebase), y habilita `CallActivity`, `CallService` y
   `CallActionReceiver` en el manifiesto (hoy con `enabled="${callsEnabled}"`).
8. **Comprobar:** `assembleDebug`, una llamada de voz y una de video entre dos emuladores o teléfonos, y **volver a medir el APK** de release.

## Qué no hacer
- No reactivar sin regenerar el certificado ni sin el token del servidor.
- No dejar `app/src/agora/` con código que no compile al moverlo: si cambia la interfaz `MotorLlamadas`, actualiza `AgoraCallManager`.
