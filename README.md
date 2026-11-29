# Cruce City

**Cruce City** es la aplicación de los vecinos del **Cruce El Milagro**: noticias y obras de la comunidad, directorio de autoridades y líderes, tienda de los vecinos, mototaxis (iTaxi), comunidad y perfil. Es un proyecto comunitario, hecho para que cualquier vecino —también las personas mayores— llegue a lo que necesita en pocos toques.

No está en Play Store: se descarga como archivo APK desde la [página de descarga](docs/index.html) (carpeta `docs/`) y se actualiza desde la propia app.

## Las tres partes

| Parte | Para quién | Tecnología | Carpeta |
|---|---|---|---|
| **App de vecinos** | Los vecinos (Android) | Kotlin, vistas XML, Firebase Auth y Firestore | `app/` |
| **Panel web de administración** | La directiva (se usa en una computadora) | React + Vite, Firebase | `cruce-dashboard/` |
| **App de administración móvil** | La directiva (Android) | Kotlin + Jetpack Compose, Firebase | `cruce-dashboard/app/` (se abre desde `cruce-dashboard/`) |

Las tres hablan con **el mismo proyecto de Firebase** (Authentication y Firestore). Además hay:

- `firestore.rules` y `firestore.indexes.json`: las reglas de seguridad y los índices de Firestore.
- `functions/`: Cloud Functions, scripts de administración y las **pruebas de las reglas** (se ejecutan contra emuladores, sin tocar datos reales).
- `docs/`: la **página de descarga** (HTML estático, sin servidor; pensada para GitHub Pages).

## Lo que este repositorio NO trae (y tú debes poner)

Por seguridad, los datos de configuración y las llaves **no están en el código**. Cada parte trae un archivo `.example` con marcadores:

| Qué | Archivo de ejemplo | Cópialo como | Qué lleva |
|---|---|---|---|
| Configuración de Firebase de la app de vecinos | `app/google-services.json.example` | `app/google-services.json` | Lo descargas de *Firebase Console › Configuración del proyecto › Tus apps (Android)* |
| Configuración de Firebase del panel web | `cruce-dashboard/.env.example` | `cruce-dashboard/.env.local` | Datos de la app web de Firebase |
| Configuración de Firebase de la app de administración móvil | `cruce-dashboard/local.properties.example` | `cruce-dashboard/local.properties` | Los mismos datos de la app web de Firebase |
| Firma de la app de vecinos (solo para el APK de release) | `keystore.properties.example` | `keystore.properties` | Ruta y claves de **tu** llave de firma |

Los archivos que copias (`google-services.json`, `.env.local`, `local.properties`, `keystore.properties`) están ignorados por git: **nunca los subas**. Guarda tu llave de firma fuera del proyecto y con copia de seguridad: si se pierde, no podrás actualizar la app ya instalada.

Necesitas tu propio proyecto de Firebase (plan Spark alcanza para empezar) con **Authentication** y **Firestore** activados. Las reglas de este repositorio (`firestore.rules`) y sus índices (`firestore.indexes.json`) se publican con la CLI de Firebase **cuando tú lo decidas**; no se despliega nada automáticamente.

## Cómo compilar cada parte

### Requisitos generales
- **Android Studio** reciente (Hedgehog o superior) con el SDK de Android instalado, y **JDK 17**.
- **Node.js 20 o superior** (panel web y `functions/`).
- La CLI de Firebase (`npm install -g firebase-tools`) si vas a usar emuladores o a publicar reglas.

### 1. App de vecinos (`app/`)
1. Copia `app/google-services.json.example` como `app/google-services.json` y reemplaza los marcadores con los datos reales de tu proyecto.
2. Abre la **carpeta raíz** del repositorio en Android Studio y espera la sincronización de Gradle.
3. Ejecuta en un teléfono o emulador (Android 8.0 o superior), o genera el APK:
   ```
   .\gradlew.bat assembleDebug
   ```
   El APK queda en `app/build/outputs/apk/debug/`.
4. Pruebas de la lógica (sin dispositivo): `.\gradlew.bat testDebugUnitTest`.
5. **APK de release firmado** (opcional): copia `keystore.properties.example` como `keystore.properties`, completa tus datos y ejecuta `.\gradlew.bat assembleRelease`. Sin esos datos el release se detiene con un mensaje que dice qué falta (la variante de depuración no los necesita).
   Para que la app detecte versiones nuevas, el número de versión se pasa al compilar: `-Pcruce.versionCode=<AAMMDDNN> -Pcruce.versionName=<nombre>`.

### 2. Panel web (`cruce-dashboard/`)
```bash
cd cruce-dashboard
npm install
cp .env.example .env.local      # y completa los datos de tu app web de Firebase
npm run dev                     # http://localhost:5173
```
Otros comandos: `npm run build` (compila a `dist/`), `npm test` (pruebas de la lógica, sin dependencias extra) y `npm run lint`.
Solo entran cuentas con el permiso `admin: true`; cómo darlo a la primera cuenta está en `functions/scripts/README.md`. El panel está pensado para usarse **en local**; no hay hosting del panel.

### 3. App de administración móvil (`cruce-dashboard/app/`)
1. Copia `cruce-dashboard/local.properties.example` como `cruce-dashboard/local.properties` y completa los cinco valores `firebase.*`.
2. Abre la carpeta **`cruce-dashboard`** en Android Studio (es un proyecto de Gradle aparte del de vecinos) y espera la sincronización.
3. Ejecuta en un teléfono o emulador (Android 8.0 o superior), o genera el APK desde esa carpeta con `.\gradlew.bat assembleDebug`.

Si faltan los valores de Firebase, la app compila pero se detiene al abrir con un mensaje que dice qué falta. Más detalles en `cruce-dashboard/README_APP_MOVIL.md`.

### Probar sin tocar datos reales (emuladores)
Desde `functions/`:
```bash
npm install
npm run emuladores          # Authentication y Firestore locales (puertos de firebase.json)
npm run emuladores:seed     # datos de ejemplo y una cuenta administradora, solo para el emulador
npm run test:rules          # pruebas de las reglas de Firestore (levanta y cierra sus propios emuladores)
```
El panel web y las apps de depuración pueden apuntar a esos emuladores (mira sus README). Nada de esto toca producción.

## La página de descarga (`docs/`)
Es una sola página estática: guía de instalación en español sencillo (incluido el aviso de Google Play Protect), botón de descarga y huellas de seguridad del archivo. Lee un archivo `version.json` (que genera el script de publicación) para mostrar la versión y el peso; si no existe, enlaza a la página de versiones del repositorio. No usa cookies, formularios ni recursos externos. Para publicarla con GitHub Pages: *Settings › Pages › Branch › carpeta `/docs`*.

## Estructura de carpetas
```
app/                  App de vecinos (Android)
cruce-dashboard/      Panel web (React) y, dentro, la app de administración móvil (Android)
functions/            Cloud Functions, scripts y pruebas de las reglas
docs/                 Página de descarga
firestore.rules       Reglas de seguridad de Firestore
firestore.indexes.json  Índices de Firestore
firebase.json         Configuración de Firebase y de los emuladores
```

## Seguridad
- Las contraseñas, llaves y datos de configuración **no se guardan en el repositorio**.
- Los datos personales de los vecinos (documento y teléfono) viven en documentos privados que solo leen su dueño y el administrador.
- Si encuentras un fallo de seguridad, **no lo publiques**: avisa primero a la directiva del proyecto.

## Licencia
**Todos los derechos reservados.** Este código se publica para que se pueda leer y revisar; no se concede permiso para copiarlo, modificarlo ni redistribuirlo sin autorización del dueño del proyecto.
