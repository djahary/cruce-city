# App de vecinos (Android)

## Configuración de Firebase (obligatoria para compilar)

`app/google-services.json` **no se publica** (es la configuración real del proyecto de Firebase de quien lo compila). Este repositorio trae
[`google-services.json.example`](google-services.json.example) con marcadores para que veas su forma.

Para compilar con tu propio proyecto de Firebase:

1. En la [consola de Firebase](https://console.firebase.google.com/) crea un proyecto (o usa el tuyo) y añade una **app de Android** con el
   nombre de paquete `com.cruceelmilagro.app`.
2. Descarga `google-services.json` desde *Configuración del proyecto › Tus apps › Android* y guárdalo como `app/google-services.json`
   (el mismo lugar del `.example`, sin la extensión `.example`).
3. Si usas el **ingreso con Google** (spec 026): activa el proveedor *Google* en *Authentication › Método de acceso* y registra en la app de
   Android las huellas **SHA-1 y SHA-256** de la llave con la que firmas (`keytool -list -v -keystore <tu .jks>`; para depuración,
   `.\gradlew.bat signingReport`). **Vuelve a descargar** `google-services.json` después de registrarlas: debe traer la sección `oauth_client`.
4. Firma de *release*: copia `keystore.properties.example` de la raíz (si existe) a `keystore.properties` con los datos de tu propia llave.
   Cada APK distribuido fuera de Play Store debe firmarse siempre con la misma llave para que las actualizaciones funcionen.

`app/google-services.json` está en el `.gitignore` de la rama pública; no lo subas.
