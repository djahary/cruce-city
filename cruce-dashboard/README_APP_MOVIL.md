# Cruce Admin — App móvil (Android nativo)

Versión móvil del panel web `Cruce Admin`, construida en **Kotlin + Jetpack Compose**.
Se conecta al **mismo proyecto Firebase** que la app de vecinos y el panel web, por lo que comparte las
mismas colecciones de Firestore y los datos son en vivo.

El diseño sigue el sistema "Moderno y cálido" y la composición **Bento Grid**:
paleta verde azulado + ámbar + crema, tipografía Nunito, modo claro y oscuro.

## Configuración de Firebase (obligatoria, una sola vez)

Los datos de Firebase **no están en el código**: salen de `cruce-dashboard/local.properties`, un archivo
que git ignora y que **nunca se sube**.

1. Copia `local.properties.example` como `local.properties` (misma carpeta que `gradlew`). Si ya lo abriste
   en Android Studio, el archivo existe: solo añade las claves `firebase.*` al final.
2. Rellena los 5 valores con los de la app web registrada en Firebase Console →
   *Configuración del proyecto* → *Tus apps* (son los mismos del `.env.local` del panel web):

   ```
   firebase.projectId=...
   firebase.applicationId=1:...:web:...
   firebase.apiKey=...
   firebase.storageBucket=....firebasestorage.app
   firebase.gcmSenderId=...
   ```
3. Haz *Sync* en Android Studio y vuelve a compilar.

La app **compila aunque falten las claves**, pero se detiene al abrir con el mensaje
"Falta la configuración de Firebase en cruce-dashboard/local.properties: …".
Así se puede compilar el repositorio sin secretos y el fallo es explícito, no silencioso.
Cualquier otro identificador futuro debe seguir el mismo mecanismo (`buildConfigField` en `app/build.gradle.kts`).

> No se usa `google-services.json`: Firebase se inicializa por código en `CruceApp.kt` con `FirebaseOptions`.
> Antes de publicar el repositorio, restringe la API key en Google Cloud (por dominio en web y por
> paquete/SHA-1 en Android).

## Cómo abrir y compilar

1. Abre Android Studio (Hedgehog o superior) → **Open** → selecciona la carpeta `cruce-dashboard`.
2. Espera el *Gradle Sync*.
3. Conecta un teléfono o emulador con **Android 8.0 (API 26)** o superior
   (la tipografía Nunito es una fuente variable y Compose solo aplica sus pesos desde API 26).
4. Pulsa **Run ▶**. También puedes generar el APK con:
   ```
   .\gradlew.bat assembleDebug
   ```
   El APK queda en `app/build/outputs/apk/debug/app-debug.apk`.
5. Pruebas de contraste de los colores del tema (claro y oscuro): `.\gradlew.bat testDebugUnitTest`.

## Probar contra emuladores (nunca contra producción)

Solo en el build **debug**. `DebugEmuladores` (`app/src/debug/`) apunta Auth (puerto 9199) y Firestore (8189) a la PC
cuando existe el archivo marcador `files/usar_emuladores.txt` dentro de la app; sin el archivo no hace nada, y en
**release** el código ni siquiera existe (hay una versión vacía en `app/src/release/`; el HTTP sin cifrar a `10.0.2.2` también es solo de debug).

1. En `functions/` (terminal 1): `npm run emuladores` (levanta Auth y Firestore; `firebase.json` define los puertos).
2. En `functions/` (terminal 2, con los emuladores arriba): siembra datos de prueba con el script
   `node scripts/seed-emuladores.js` *(con las variables `FIRESTORE_EMULATOR_HOST=127.0.0.1:8189` y
   `FIREBASE_AUTH_EMULATOR_HOST=127.0.0.1:9199`)*. Si no hay emuladores abiertos, `npm run emuladores:seed` los abre, siembra y los cierra.
   El script se niega a correr contra algo que no sea local. Crea el administrador **`admin@test.local`** (contraseña `Prueba123`, con el claim `admin`)
   y `autoridades` / `lideres` con los campos reales.
3. Instala el debug en un emulador de Android: `.\gradlew.bat installDebug`, ábrelo una vez y ciérralo, y escribe el marcador:
   ```
   adb shell run-as com.mypk2.myapplication sh -c "mkdir -p files && echo 10.0.2.2 > files/usar_emuladores.txt"
   ```
   (Para volver a producción: `adb shell run-as com.mypk2.myapplication rm files/usar_emuladores.txt`.)
   O, con el 8189 vivo y el AVD encendido: `python sdd/tools/humo/sembrar_admin_movil.py marcador` (también lo hace `sembrar`, **antes** de escribir nada). Ambos **esperan a que el AVD termine de arrancar** (`sys.boot_completed = 1`, hasta 180 s), crean el marcador y lo **comprueban**; si no pueden, **fallan con error** (código 2) y `sembrar` no siembra. Sembrar sin AVD a propósito exige `--sin-avd`. **Créalo ANTES de entrar.**
4. Abre la app y entra con `admin@test.local` / `Prueba123`. En `logcat` aparece `CruceEmu: Firebase → EMULADORES…`.
5. **Franja roja «Conectado a PRODUCCIÓN»:** si el build debug no encuentra el marcador, una franja roja fija lo dice en todas las pantallas (también en la de entrar):
   esa app está hablando con el Firebase real. Con el marcador no se ve nada. `python sdd/tools/humo/sembrar_admin_movil.py sin-marcador` la provoca a propósito.
   La franja existe solo en **debug** (`app/src/debug/.../FranjaProduccion.kt`); en `release` hay una versión que solo muestra el contenido.

## Acceso

Inicio de sesión **real** con Firebase Auth. Solo entra una cuenta con el *custom claim*
`admin: true`. El claim se asigna con `functions/scripts/set-admin.js` (ver `functions/scripts/README.md`).
No hay usuario ni contraseña de ejemplo.

## Navegación

Barra inferior con 5 destinos: **Inicio (Dashboard), Noticias, Tienda, iTaxi y Más**.
**Más** agrupa en una cuadrícula de 8 tarjetas: Comunidad, Plan de Obras, Vecinos, Membresías, Directorio, Configuración, **Reportes de la app**
(con «· N nuevos») y **Historial de acciones**, y al final **Cerrar sesión**.

## Módulos (todos funcionales contra Firestore)

| Módulo | Colección(es) Firestore | Acciones |
|---|---|---|
| Dashboard | `users`, `solicitudes_vendedor`, `solicitudes_chofer`, `solicitudes_publicidad`, `productos`, `obras`, `publicaciones`, `appConfig/home` | indicadores, gráfico del muro, "Por aprobar", dato del día |
| Noticias | `noticias`, `appConfig/home` | CRUD noticias, frase del día, datos educativos, notifica a todos |
| Tienda | `solicitudes_vendedor`, `productos`, `users`, `promociones`, `publicidad`, `solicitudes_publicidad` | aprobar vendedores, moderar productos, gestionar tiendas, promos y publicidad |
| Comunidad | `publicaciones`, `users` | moderación en tiempo real, destacar, eliminar |
| Obras | `obras` | CRUD, línea de tiempo de avances, notifica a todos |
| Vecinos | `users` | activar roles Admin / Vendedor / Chofer |
| iTaxi | `choferes_activos`, `viajes`, `solicitudes_chofer`, `users` | choferes en línea, viajes en vivo, aprobar choferes |
| Configuración | `appConfig/global`, `users/*/notificaciones`, `notificaciones` | ajustes y difusión masiva push |
| Directorio | `autoridades`, `lideres` | ver en vivo, crear, editar y eliminar (con confirmación); lo mismo que lee el Directorio de la app de vecinos |
| Membresías | `appConfig/membresia`, `membresia_cobro/actual`, `membresia_pagos`, `membresia_ajustes`, `membresia_admin`, `users`, `productos`, `promociones`, `publicidad`, `choferes_activos` | revisar pagos con su constancia, aprobar, rechazar, reaplicar, ajustar días, historial, buscador, configuración del cobro (ver abajo) |
| Reportes de la app | `reportes_app`, `reportes_app/{id}/adjuntos/captura`, `users/{uid}/privado/datos` (solo el teléfono, al pulsar) | bandeja con filtros, detalle con captura y teléfono, marcar visto (automático) y resolver (ver abajo) |
| Historial de acciones | `auditoria` (solo lectura), `users/{uid}` (el nombre de cada administrador) | lista de 20 en 20, filtros por administrador y por tipo de acción (ver abajo) |

## Diseño (para quien toque una pantalla)

- **Todo color y tamaño de letra sale de `ui/theme/`** (`Color.kt`, `Type.kt`, `Dimens.kt`, `Theme.kt`). Nada de
  `Color(0x…)` ni `fontSize` sueltos en las pantallas: se usa `MaterialTheme.colorScheme`, `MaterialTheme.cruce`
  (éxito, advertencia, información, acento, gráficos) y `MaterialTheme.typography`.
- Las pantallas "hub" (Dashboard, Más) se arman con `BentoTile` (6 variantes: Acción, Dato, Media, Lista,
  Destacado, Cálido) y `BentoGrid`; **máximo una tarjeta Destacado por pantalla**. Listas y formularios son lineales.
- Los componentes comunes están en `ui/components/` (`CruceCard`, `StatusBadge`, `SectionHeader`, `EmptyState`,
  botones, `BentoTile`).
- Las paletas son las mismas que la app de vecinos y el panel web (`Theme.kt` en esta app, `colors.xml` en la de vecinos y `tokens.css` en el panel).

## Estructura

```
app/src/main/java/com/mypk2/myapplication/
├── CruceApp.kt              Inicializa Firebase desde BuildConfig (local.properties)
├── MainActivity.kt          Gate de sesión + tema
├── data/                    Repo.kt (Firestore), AdminAuth.kt (login real), Models.kt, DataCache.kt,
│                            DirectorioRepo/Validacion/Orden.kt, DatoDelDia.kt
│   └── membresia/       Vigencia, ValidacionMembresia, Membresia (modelos), ImagenTope, ConsecuenciasConfig (puros, con pruebas JVM),
│                        MembresiaRepo (lecturas) y MembresiaOperaciones (aprobar, rechazar, ajustar, regalo, configuración)
│   └── auditoria/       AccionesAuditoria (las 21 acciones), EntradaAuditoria (la entrada de 6 campos y su contador), LecturaAuditoria
│                        (puros, con pruebas JVM) y AuditoriaRepo (`ejecutarConAuditoria`, borrado con imágenes, lectura del historial)
│   └── privado/         Direccion (027), Cuenta (026) (puros) y PrivadoOperaciones (aprobar y rechazar solicitudes, corregir teléfono, liberar DNI)
│   └── usuarios/        Baja y NombreDeCuenta (puros) y CuentasRepo (suspender, reactivar, roles, completar baja)
│   └── imagenes/        ContratoImagenes, VersionImagen, PlanImagenes, LecturaImagenes, UrlImagen (puros), Miniatura y ImagenesRepo
│   └── solicitudes/     EstadoSolicitud (solo las `Pendiente`)
│   └── reportes/        ReportesLogica (categorías, estados, Android, filtros, contador; puro, con pruebas JVM), Reporte (modelo tolerante),
│                        ReportesRepo (lecturas) y ReportesOperaciones (cambiar estado en una transacción)
└── ui/
    ├── Navigation.kt        Scaffold + barra inferior + NavHost
    ├── theme/               Color, Type, Dimens, Theme (claro/oscuro)
    ├── components/          Tarjeta, insignia, encabezado, estado vacío, botones, BentoTile
    └── screens/             Login + módulos + Más; MembresiasScreen.kt y screens/membresia/ (pestañas, constancia, ajuste, configuración);
                         ReportesScreen.kt y screens/reportes/ (lista, estado de la lista, detalle)
app/src/debug/               DebugEmuladores (solo debug) + red sin cifrar hacia los emuladores
app/src/release/             DebugEmuladores vacío (el APK publicado no apunta a emuladores)
```

## Membresías

Misma funcionalidad que la pantalla Membresías del panel web, pensada para un teléfono. Las reglas están en `firestore.rules`. Las fórmulas (`Vigencia.kt`) y la validación son **copia de
`cruce-dashboard/src/membresia/vigencia.js` y `validacion.js`** y sus pruebas reutilizan los mismos vectores: si una fórmula cambia,
se pide en el contrato y se cambia en las dos.

- **Pestañas:** Pendientes (en vivo) · Vencen pronto (≤ 7 días, incluye el mes gratis) · Vencidas · Historial (pagos resueltos y ajustes,
  de 10 en 10) · Configuración. Arriba, cuatro tiles de resumen y un buscador: el nombre filtra en pantalla; código, recibo (`R-000123`
  o `123`) y número de operación (8 dígitos) hacen una consulta exacta en el servidor.
- **Aprobar** (constancia con la captura ampliable, periodo que se otorgaría, avisos): relee la hora **del servidor** y bloquea si el
  teléfono difiere más de 10 minutos; una **transacción** da el número de recibo y deja el pago `Aprobado`; después copia el vencimiento
  (productos, anuncios, banners, y `users.venceX` al final) y avisa al vecino. Si el paso 2 falla, el historial ofrece **Reaplicar**.
- **Choferes:** quedar sin vigencia (ajuste negativo, con el cobro activo) **borra** su documento de `choferes_activos`; las reglas no
  dejan al admin actualizarlo. Con el cobro apagado no se quita a nadie.
- **Tienda e iTaxi:** aprobar una solicitud pide confirmación con el nombre y, con el cobro activo, da el **regalo de bienvenida**
  (una sola vez por cuenta y rol). Todo banner o anuncio que Tienda escribe lleva `vendedorVenceEl` (perfil leído al guardar).
- **Sin conexión:** aprobar, rechazar, ajustar y guardar la configuración **no se encolan**: leen del servidor antes de escribir y
  fallan con «Sin conexión» sin dejar nada pendiente.
- **No incluye** «Sincronizar membresías» (solo el web: leería todos los productos con sus imágenes por datos móviles).

**Cuota de Spark y datos móviles (estimación con supuestos, no medida).** Abrir Membresías = 2 lecturas de configuración + los pagos
pendientes (en vivo) + 2 consultas de cuentas con rol (1 lectura por cuenta) + 1 `count()` para el Dashboard; la constancia pide 1 perfil
y 1 `count()`. Aprobar ≈ 5 lecturas + (productos + banners + anuncios del vendedor) y ≈ 5 + N escrituras. Lo que más pesa en el teléfono es
la **salida de datos** (cada captura, hasta 300 000 caracteres): el historial se pide de 10 en 10 y solo al abrir esa pestaña, y el QR se
comprime a ≤ 300 000 caracteres antes de subirlo.

**Probar:** `npm run emuladores:seed -- --escenario=gratis|activa|apagada` (en `functions/`, con el emulador de Firebase de desarrollo
ya vivo en 8189/9199), APK `debug` (lee `files/usar_emuladores.txt`) y entrar como `admin@test.local` / `Prueba123`.

## Reportes de la app

Bandeja de los problemas que los vecinos mandan desde **Perfil › Reportar un problema** (spec 025; contrato y reglas en
`sdd/specs/025-reportes-de-problemas/plan-seguridad.md` y `firestore.rules`). La lógica (`ReportesLogica.kt`: categorías, estados,
nombre de Android, filtros, contador) es **copia de `cruce-dashboard/src/reportes/`** del panel web y sus pruebas llevan los mismos vectores.

- **Qué lee.** Al abrir: una consulta de 21 reportes (se muestran 20; **Cargar más** pide los siguientes con cursor, sin duplicados) y un
  `count()` de los nuevos. **El listado nunca toca `adjuntos`**: la captura (hasta 200 000 caracteres) se lee **solo al abrir el detalle**, 1 lectura,
  y solo si el reporte dice `tieneCaptura`. El teléfono sale de `users/{uid}/privado/datos` **solo al pulsar «Ver teléfono de contacto»**
  (1 lectura, nunca a `Log` ni a `DataCache`). Todas las lecturas son del servidor (`Source.SERVER`).
- **Qué escribe.** Solo el estado, en **una transacción**: `estado`, `actualizadoEn` (hora del servidor) y `actualizadoPor` (uid del
  administrador), nada más (el documento pasa de 11 a 13 campos). `nuevo → visto → resuelto`, solo hacia adelante; `nuevo → resuelto` vale.
  Abrir el detalle de un reporte que la lista leyó como `nuevo` lo pasa a `visto` solo (una vez por apertura); **Marcar como resuelto**
  pide confirmación, y al resolver **borra `adjuntos/captura` en la misma transacción**. Si otra persona cambió el reporte mientras estaba
  abierto, no se escribe nada: «Otra persona cambió este reporte…» y se muestra el estado actual. Sin conexión no se encola nada.
- **Qué muestra.** Pestañas **Nuevos · Vistos · Resueltos · Todos** (Nuevos por omisión, con conteo; «99+» desde 100; el Dashboard muestra el
  número exacto), menú de **Categoría** (7), tarjetas con estado escrito (no solo color), y detalle con datos técnicos (app y código,
  Android con nombre comercial —«API n» si no se conoce—, modelo). **La descripción es texto**: nunca HTML ni enlaces. Un código de categoría
  fuera del contrato se muestra como «Otra».
- **Índices compuestos que hacen falta en producción** (ya están en `firestore.indexes.json`, falta **desplegarlos**; el emulador no los exige):
  `estado + creadoEn ↓`, `categoria + creadoEn ↓` y `estado + categoria + creadoEn ↓`. Sin ellos, el filtro falla con «Falta preparar el servidor
  para este filtro».
- **Costo (estimado).** Abrir la bandeja ≈ 21 lecturas + 1 por cada 1 000 contados; cada página nueva ≈ 21; el detalle ≈ 1 (captura) +
  1 si se pide el teléfono; cambiar el estado ≈ 1 lectura + 1 escritura (+ 1 borrado si hay captura) y 1 lectura para mostrar la hora del servidor.

**Probar:** con el Firebase de desarrollo vivo (8189/9199), `python sdd/tools/humo/sembrar_reportes.py sembrar` (≈ 45 reportes: 24 nuevos,
12 vistos y 9 resueltos; 5 con captura; uno de 500 caracteres con saltos, uno con HTML, uno con Android desconocido y uno sin perfil),
`... masivo 80` (para el «99+») y `... limpiar` al terminar. Luego APK `debug` y `admin@test.local` / `Prueba123`.

## Registro de acciones de los administradores (spec 030) y bajas (spec 028)

Contrato en `sdd/specs/030-registro-de-acciones-de-admins/plan-seguridad.md`; la lógica pura (`data/auditoria/`) es **copia de `cruce-dashboard/src/auditoria/`**
y sus pruebas llevan los mismos vectores.

- **Qué escribe.** Cada acción sensible es **UNA transacción** (`AuditoriaRepo.ejecutarConAuditoria`) que lee `auditoria_contador/{miUid}`, lo sube a
  `n + 1` y escribe `auditoria/{miUid}_{n}` (exactamente 6 campos: `adminUid`, `accion`, `ruta`, `uidAfectado`, `resumen`, `en` del servidor) **junto con la
  acción**. **Siempre se escribe** (decisión 0027, punto 3: no hay interruptor). Las reglas la exigen: sin la entrada, la acción se rechaza entera.
  El resumen **nunca** lleva teléfono, DNI, dirección, correo ni motivo libre. Sin conexión no se encola nada: «Sin conexión… No se cambió nada».
- **Acciones del móvil (16 de las 22):** aprobar y rechazar chofer y vendedor, aprobar y rechazar pago, suspender, reactivar, cambiar un rol, corregir
  teléfono, liberar DNI, completar baja, ajustar días / regalo / vencimiento aplicado (`membresia_ajustada`), cambiar la configuración de la membresía, borrar
  publicación o producto (`contenido_borrado`) y resolver un reporte (el «visto» no se registra). Las otras 6 (borrar pagos, revertir una baja, publicar versión,
  borrar el registro, borrar una constancia y la limpieza de datos vencidos) son solo del panel web (el móvil solo muestra la limpieza en el Historial); una prueba JVM (`CoberturaDeAccionesTest`) lo vigila.
- **No se auditan** (0026 §11): noticias, obras, banners, anuncios, directorio, `destacado`, el «visto» de un reporte y las solicitudes de publicidad.
- **Historial de acciones** (Más, octava tarjeta): la más reciente arriba, de 20 en 20 (se piden 21, **Cargar más** con cursor), **Actualizar**, menús
  **Administrador** y **Tipo de acción** (combinables; agrupado), tarjetas con fecha de Lima, acción con insignia de grupo, administrador (nombre de
  `users/{uid}`, 1 lectura por administrador y en memoria; si no existe, los 8 primeros caracteres del uid), «Sobre:» en lenguaje simple (el DNI nunca) y
  resumen. **Solo lectura**: no hay editar ni borrar ni botón de limpieza. Costo: abrir ≈ 21 lecturas + 1 por administrador; cada «Cargar más» ≈ 21.
  **Índices** (declarados en `firestore.indexes.json`, falta **desplegarlos**; el emulador no los exige): `adminUid + en ↓`, `accion + en ↓`,
  `adminUid + accion + en ↓`. Sin ellos el filtro dice «Falta preparar el servidor para este filtro».
- **Bajas pendientes** (Vecinos): si algún perfil trae `enBaja`, aparece la tarjeta «**Bajas pendientes: N**» (0 lecturas nuevas: `users` ya está cargado). Cada
  fila: «Baja pedida hace X», **Atascada** (> 1 h) o **En proceso**; solo las atascadas ofrecen **Completar baja**, que confirma con el nombre y hace **UNA
  transacción**: relee la marca, escribe `consentimientos/{uid}` (solo `avisoVersion`, `avisoEn` y `bajaEn` del servidor; decisión 0027, punto 4), borra
  `privado/datos`, `dnis/{dni}` (si es de esa cuenta) y `users/{uid}`, y deja `baja_completada`. Lo que el vecino no alcanzó a borrar (publicaciones, pedidos,
  chats) **no** lo borra el admin desde el móvil. La cuenta de acceso (Google) tampoco se toca.
- **Cambios de la 031** (decisión 0029, punto 3): al **resolver un pago** (aprobar o rechazar) y al **rechazar** una solicitud de chofer se escribe
  `resueltoEn` (hora del servidor); al **quitar un rol** cuya solicitud sigue `Aprobado`, esa solicitud pasa a `estado: "Baja"` con `resueltoEn`, en la misma
  transacción de `rol_cambiado`. Hasta el paso B son opcionales; en el B las reglas los exigen. La acción nueva `limpieza_vencidos` (la 22.ª) ya está en la lista del móvil (etiqueta, grupo y resumen «tabla: N borrados»), pero el móvil no la ejecuta: no hay pantalla de limpieza.

## Solicitudes con dirección (spec 027) y cuentas (spec 026)

- **Revisión compartida** (`RevisionSolicitud`): iTaxi › Aprobación y Tienda › Solicitudes abren la **misma** pantalla: lo que trae la solicitud, la **Dirección**
  y la **Referencia** (1 lectura de `…/documentos/direccion`, solo al abrir y del servidor), **Abrir en el mapa** (`ACTION_VIEW` a
  `https://www.google.com/maps/search/?api=1&query=<dirección, Pacasmayo, La Libertad, Perú>`, igual que el web) y la casilla **«Dirección verificada en persona»**.
  **Aprobar** solo se activa con la casilla y con una dirección válida (el motivo se escribe debajo); una solicitud antigua sin dirección dice «Falta la
  dirección» y solo se puede **rechazar**. La dirección y el teléfono **nunca** van a `Log`, a `DataCache` ni a una captura.
- **Aprobar = UNA transacción:** relee la solicitud (`Pendiente`) y la dirección, escribe el rol en `users`, la solicitud en `Aprobado` (ya **no se borra**) y la marca
  `{verificadaPor: mi uid, verificadaEn: servidor}`, más la entrada. El regalo de bienvenida (023) va después, aparte. **Rechazar chofer** = una transacción (perfil +
  solicitud `Rechazado` + `resueltoEn`); **rechazar vendedor** = una transacción que borra la solicitud y su dirección (`solicitud_vendedor_rechazada`).
- **Solo las `Pendiente`:** la lista de Tienda, la de iTaxi y los conteos del Dashboard (con `count()`) miran solo `estado == "Pendiente"`.
- **Vecinos:** el celular se rotula «**declarado, no verificado**». **Corregir celular** (validación de 9 números que empiezan por 9; solo cambia `telefono`;
  `telefono_corregido` sin el número) y **Liberar DNI** (lee `dnis/{dni}` antes: «ya está libre» o confirma con el nombre; borra la reserva; `dni_liberado` con ruta
  `dnis/(liberado)`, sin el DNI). Para una cuenta falsa que ocupó un DNI ajeno: suspenderla y liberar. El texto de la dirección no se corrige desde el móvil.

## Imágenes (spec 022)

Las fotos viven fuera del documento principal (`…/imagenes/mini` y `…/imagenes/1…3`, cada una `{version, data}`); el principal solo trae `imagenesVersion` y
`numImagenes`. **El móvil NO sube fotos**: pega un enlace `https://`. Lógica pura en `data/imagenes/` (copia de `cruce-dashboard/src/imagenes/`, con los 3 vectores
de `vectores-version.json`).

- **Lee** solo `imagenes/mini`, de las filas visibles (listas `LazyColumn`), con una caché **en memoria** de 60 miniaturas (clave `ruta#versión`; no se guarda
  nada en el teléfono). Noticias, Obras, Banners, Anuncios y el detalle de Comunidad la usan; **la lista de Productos no muestra foto**. **Nada lee `imagenes/1…3`**
  (lo vigila una prueba JVM).
- **Editar** Noticias, Obras, Banners y Anuncios es un `update` con **solo los campos que cambiaron** (antes un `set` reemplazaba el documento y borraba la foto
  subida desde el panel web). Un documento viejo con la foto en base64 dentro del principal la pierde al editar (las reglas del paso B no dejan guardarla de
  nuevo): el formulario lo avisa. **La URL se valida** (`https://`, sin espacios, ≤ 500) antes de tocar la base.
- **Borrar** (publicación, producto, noticia, obra, banner, anuncio) borra sus `imagenes/*` **en la misma transacción**.
- **Publicar un anuncio** (Tienda › Publicidad) = una transacción con el principal sin base64, `imagenes/mini` (generada en el teléfono, ≈ 200 px, ≤ 15 000
  caracteres), `imagenes/1` (la de la solicitud, ≤ 300 000), `imagenesVersion` y la solicitud en `publicado`. Si la imagen está rota o pesa demasiado, se dice y no se
  escribe nada.

## Cartel de Inicio (decisión 0034)
Más › **Cartel de Inicio**: el aviso que la app de vecinos muestra a casi toda la pantalla al entrar.
- **Lista:** miniatura, título, estado (**Se muestra hoy**, **Programado**, **Terminado**, **Apagado**), días y a dónde lleva.
- **Crear y editar:** título (2 a 80), imagen de la galería (vertical; se reduce sola a 1280 px de lado largo, q 80 → 50, ≤ 300 000 caracteres), vista previa en un marco de teléfono con el botón de destino, **primer y último día** (atajos «Hoy, 1 día», «3 días», «7 días»; el último día se muestra entero), «Al tocar el cartel, llevar a…» (lista cerrada; por omisión «No lleva a ningún lado») y activo.
- **Máximo 3 activos a la vez** (que se cruzan en fechas): el panel lo impide con un mensaje. **Eliminar** pide confirmación y borra también la imagen.
- Datos: `carteles/{id}` y `carteles/{id}/imagenes/completa` (`{version, data}`, sin miniatura). Cada acción es una transacción. **No lleva entrada de auditoría** (las reglas no la piden). Código: `data/carteles/` (reglas puras con pruebas en `CartelReglas`) y `ui/screens/CartelScreen.kt`.

