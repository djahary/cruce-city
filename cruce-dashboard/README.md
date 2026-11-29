# Panel de administración de Cruce City (web)

Panel en **React + Vite** para la directiva de Cruce El Milagro: noticias, obras, directorio, tienda, iTaxi, comunidad y
vecinos. Se usa **solo en local**: no hay hosting del panel.

> El diseño sigue el sistema «Moderno y cálido» y la composición Bento Grid: los colores y medidas salen de los tokens de
> `src/styles/tokens.css` y los componentes comunes están en `src/components/ui/`.

## Cómo correrlo

Necesitas Node.js 20 o superior.

```bash
cd cruce-dashboard
npm install
cp .env.example .env.local     # y completa los datos de tu app web de Firebase
npm run dev                    # abre http://localhost:5173
```

Si falta `.env.local` (o sigue con los marcadores `tu-…`), el panel muestra un aviso con las variables que faltan.
`.env.local` está ignorado por git: **no lo subas**. Los datos salen de *Firebase Console → Configuración del proyecto →
Tus apps → Configuración de SDK*.

Otros comandos: `npm run build` (compila a `dist/`), `npm run preview` (sirve lo compilado), `npm run lint` y `npm test`
(pruebas de la validación del Directorio, con `node --test`: no instala nada extra).

### Quién puede entrar
Solo cuentas de Firebase Auth con el permiso (*custom claim*) `admin: true`. Para dárselo a una cuenta mira
[`functions/scripts/README.md`](../functions/scripts/README.md). Las reglas de Firestore exigen el mismo permiso para escribir.

### Probar sin tocar producción (emuladores)
Con `VITE_USE_EMULATORS=true` en `.env.local` el panel usa los emuladores de Auth (puerto 9199) y Firestore (8189) de
`firebase.json` (otros puertos con `VITE_EMULATOR_AUTH_PORT` / `VITE_EMULATOR_FIRESTORE_PORT`). Levántalos con
`npm run emuladores` en `functions/` y, en otra terminal, `npm run emuladores:seed` (crea `admin@test.local` con clave `Prueba123`
y datos de ejemplo, incluidos `autoridades` y `lideres`).

## Cómo está organizado

```
src/
  styles/tokens.css       ÚNICO lugar con colores (claro y oscuro) y medidas del sistema de diseño
  styles/base.css         reset, tipografía (Nunito local), foco visible, tablas y formularios
  styles/components.css   estilos de los componentes, bento, menú y utilidades de página
  components/ui/          Button, Card, Badge, Table, Modal, Field, PageHeader, EmptyState, Tile (+ Bento)
  components/Sidebar.jsx  menú agrupado (cajón en pantallas angostas: layouts/AdminLayout.jsx)
  pages/                  una página por pantalla (Dashboard, Noticias, Obras, Directorio, Tienda, iTaxi…)
  directorio/             validación (con pruebas), acceso a Firestore y modelos del Directorio
  privado/                lectura de datos personales (DNI, celular, documentos del chofer): `users/{uid}/privado/datos` y
                          `solicitudes_chofer/{uid}/documentos/identidad` (solo el admin los lee)
  membresia/              membresías: `vigencia.js` y `validacion.js` (fórmulas del contrato, con pruebas), `repositorio.js` (Firestore),
                          `imagen.js` (QR y capturas en base64 sin prefijo) y `useAhora.js`
  firebase/config.js      lee las variables VITE_FIREBASE_*
  tema.js                 tema Claro / Oscuro / Sistema (se elige en Configuración)
```

### Reglas para tocar la interfaz
- **Nada de colores sueltos** (`#abc`, `rgb()`, `style={{ color… }}`): usa las variables `--cruce-*` o las clases/componentes.
  No debe haber colores literales fuera de `tokens.css` (se revisa con una búsqueda de `#`, `rgb(` y `style={{` en `src/`).
- Si cambias un color de `tokens.css`, comprueba el contraste (WCAG AA: 4,5:1 en texto normal y 3:1 en texto grande), en claro y en oscuro.
- Botones con texto visible; un botón solo de ícono lleva `aria-label`. Tablas con `<Table caption="…">` y `scope="col"`.
- Las pantallas "hub" (como el Resumen) se arman con `Bento` + `Tile`; listas, tablas y formularios van lineales.
- La paleta de gráficos (`--cruce-chart-1…5`) es la misma que usa la app de administración móvil.

### Notas
- El mapa de iTaxi usa Leaflet (instalado como dependencia, sin CDN) y teselas de OpenStreetMap: necesita internet para ver el mapa y debe mantener visible la atribución «© OpenStreetMap».
- El **dato del día** que se ve en el Resumen sigue la fórmula común a los tres clientes (`src/datoDelDia.js`): `índice = (díaDelAño − 1) mod tamañoDeLaLista`, día del año en la zona horaria America/Lima.
- El **Directorio** lee y escribe las colecciones reales `autoridades` (`cargo`, `nombreApellido`) y `lideres` (`calle`, `nombreApellido`,
  `celular`); el contrato y la validación son los mismos que usa el admin móvil.
  Escribe con `addDoc`/`updateDoc` de campos concretos/`deleteDoc` y solo avisa de éxito cuando el servidor lo confirmó.
- **Datos personales:** el DNI y el celular de los vecinos y los documentos del chofer ya no están en el perfil público; el panel los lee de `users/{uid}/privado/datos` y `solicitudes_chofer/{uid}/documentos/identidad` (`src/privado/`).
- **Cuota de Spark, para tenerla presente (no se optimiza todavía):** cada carga de **Vecinos** lee `users` completo **más** `privado` completo, es decir 2 lecturas por vecino: con 200 a 500 vecinos son **400 a 1000 lecturas por carga** (el límite de Spark es 50 000 al día). Es aceptable porque el panel es solo local y lo usa un administrador; hay que tenerlo en cuenta al calcular la cuota. Los documentos de `users` traen `fotoPerfil` en base64, así que también pesan en la salida de datos.
- **Membresías:** la pantalla `/membresias` aprueba o rechaza los pagos por QR de Yape que envían vendedores y choferes, muestra quién vence pronto o ya venció, deja ajustar días con motivo y configura el cobro (interruptor, fecha de inicio, precios, días gratis, QR). Las fórmulas viven en `src/membresia/vigencia.js` (única fuente en el panel, con pruebas; el admin móvil copia esa lógica). Aprobar = transacción (recibo + contador) y luego copiar el vencimiento a productos, anuncios, banners y chofer; el perfil se actualiza al final y sirve de marca de «terminado» (hay **Reaplicar**). Al aprobar una solicitud de vendedor o de chofer con el cobro activo se concede el **regalo de bienvenida** una sola vez por cuenta y rol. Tienda escribe `vendedorVenceEl` en banners y anuncios. Aprobar chofer y aprobar vendedor piden confirmación con el nombre del vecino. Cuando un ajuste negativo (o Sincronizar) deja a un chofer **sin vigencia**, el panel **borra su documento de `choferes_activos`** para que deje de aparecer y de recibir solicitudes de inmediato (las reglas no dejan actualizarlo al admin, pero sí borrarlo); al aprobar o reactivar, el chofer reaparece solo con su siguiente posición. El cobro nace **apagado**.
- **Cuota de Spark de Membresías (estimada, no medida; no se optimiza todavía):** abrir la pantalla lee la configuración, los pagos pendientes, **1 documento por cuenta con rol** (2 si tiene los dos roles) y 20 del historial; con 100 cuentas son unas 130 lecturas. Aprobar un pago suma 4 lecturas más los productos, banners y anuncios del vendedor. La **salida de datos** pesa más que las lecturas: cada pago trae su captura (hasta 300 000 caracteres) y cada `users` trae `fotoPerfil`; una página de 20 pagos puede bajar de 2 a 6 MB. «Sincronizar membresías» lee todos los productos con sus imágenes: úsalo solo cuando haga falta.
- Los administradores no se gestionan desde el panel sino con el script `set-admin` (`functions/scripts/README.md`).
- **Versiones de la app:** la pantalla `/versiones` (menú **Aplicación › Versiones**) publica la versión que los vecinos ven al abrir la app. Escribe `appConfig/version` (7 campos exactos, que también valida `src/version/validacion.js` igual que las reglas, con una prueba de paridad contra `functions/test/version.cases.js`) y, **en la misma transacción**, una entrada en el historial `versiones_publicadas` (solo se añade; la lee y la crea solo el admin). La vista previa lee los textos de `app/src/main/res/values/strings.xml` (prefijo `actualizacion_`, solo lectura; `vite.config.js` deja al servidor de desarrollo servir esa carpeta). Hacer una versión **obligatoria** pide confirmar las consecuencias; **«Quitar la obligación»** baja la mínima a 0 sin borrar el documento (la app se queda con la obligatoria guardada hasta que vuelve a consultar). No hay «volver a una versión anterior»: Android no baja de versión.

### Publicar una versión (flujo completo)
La publicación usa el script `publicar-version`, una herramienta de lanzamiento que **no** forma parte de este repositorio público. El flujo es:
1. Proponer el código de versión `AAMMDDNN` (año, mes, día y número del día) y compilar y firmar el APK de release con tu llave: `-Pcruce.versionCode=<código> -Pcruce.versionName=<nombre>`.
2. Preparar los datos: el script lee el APK de verdad (paquete, código y nombre), calcula su SHA-256 y su peso, y comprueba la huella del certificado de firma.
3. Subir el APK al Release de GitHub como `cruce-<código>.apk` y verificar la descarga (peso y SHA-256 deben coincidir).
4. En el panel: Aplicación › Versiones › «Cargar los datos del script» → revisar la vista previa → publicar.
5. Copiar el `version.json` que deja el script a `docs/version.json` y publicar la página de descarga (`docs/`, GitHub Pages).
La primera publicación real la hace el dueño del proyecto con su llave y su cuenta de GitHub.
- **Reportes de la app:** la pantalla `/reportes-app` (menú **Aplicación › Reportes de la app**, con el número de nuevos) es la bandeja de lo que los vecinos mandan desde Perfil › Reportar un problema (colección `reportes_app`; su forma y sus reglas están en `firestore.rules`). Lista de 20 en 20 (la más reciente primero) con pestañas **Nuevos · Vistos · Resueltos · Todos** y filtro por categoría. Al **abrir** un reporte que está en «nuevo» se marca **«visto» solo** (una escritura; si falla, avisa y se puede seguir leyendo). **«Marcar como resuelto»** cambia el estado y **borra la captura en la misma transacción** (todo o nada). La **captura** se lee solo al abrir el detalle (el listado nunca la baja) y el **teléfono** del vecino solo al pulsar «Ver teléfono de contacto» (`users/{uid}/privado/datos`; nunca se copia al reporte). Sin tiempo real: «Actualizar» y el contador del menú (una lectura por agregación al abrir el panel, al volver a la pestaña tras 5 minutos, con Actualizar y al cambiar un estado).
  - **Índices que hacen falta en producción** (los añade Seguridad en `firestore.indexes.json`; el emulador no los exige): `reportes_app (estado ASC, creadoEn DESC)`, `(categoria ASC, creadoEn DESC)` y `(estado ASC, categoria ASC, creadoEn DESC)`. Sin ellos, las pestañas y el filtro de categoría muestran «Falta preparar el servidor para este filtro».
  - **Costo (estimado, no medido):** abrir la bandeja ≈ 21 lecturas + 1 del contador; cada detalle con captura 1 (+1 de las reglas); «visto» o resolver 1 lectura + 1 escritura (+1 borrado con captura). Uso normal ≈ 150 lecturas al día. Lógica pura con pruebas en `src/reportes/`.
- **Vecinos: «Corregir teléfono» y «Liberar DNI»:** el teléfono de cada vecino es un dato *declarado, no verificado* (lo escribe él al registrarse con Google); el administrador lo corrige con «Corregir teléfono» (escribe solo `telefono` en `users/{uid}/privado/datos`, 9 números que empiezan por 9). «Liberar DNI» borra la reserva `dnis/{dni}` (un DNI, una cuenta) después de comprobar en persona a quién pertenece; la cuenta y los datos del vecino no se tocan y él vuelve a poner su DNI desde la app.
- **Solicitudes de chofer y de vendedor: dirección verificada en persona:** cada solicitud trae su dirección y referencia en un documento privado (`documentos/direccion`, solo la leen su dueño y el administrador). El detalle la muestra con «Abrir en el mapa» (búsqueda por texto con la localidad de `SUFIJO_MAPA` en `src/privado/direccion.js`, sin guardar coordenadas) y **«Aprobar» queda deshabilitado hasta marcar «Dirección verificada en persona»**; al aprobar, en el mismo lote se anota quién la verificó y cuándo. Una solicitud sin dirección se puede rechazar pero no aprobar.
- **Historial de acciones (registro de los administradores):** la pantalla `/auditoria` (menú **Aplicación › Historial de acciones**) lista, de 20 en 20 y con filtro por tipo de acción y por administrador, lo que dejan las acciones sensibles del panel en `auditoria`. Cada acción (aprobar o rechazar una solicitud o un pago, suspender o reactivar, cambiar un rol, corregir un teléfono, liberar un DNI, ajustar la membresía o su configuración, borrar contenido, resolver un reporte, publicar una versión, completar una baja) es **una sola transacción** (`src/auditoria/repositorio.js`): lee `auditoria_contador/{miUid}`, lo sube y escribe `auditoria/{miUid}_{n}` junto con la acción, porque las reglas exigen esa entrada en la misma operación. La entrada no lleva datos personales (nunca el teléfono, el DNI ni el texto de una dirección). El nombre del administrador se lee de `users/{uid}` una vez por administrador. Solo lectura: no se edita ni se borra nada.
- **Cuentas con baja atascada:** la pantalla `/bajas` lista las cuentas con la marca `enBaja` (el vecino pidió eliminar su cuenta y su app no terminó). Una baja de más de 1 hora se puede **completar**: una transacción borra los datos privados, la reserva del DNI y el perfil, y deja la entrada `baja_completada`. La cuenta de acceso (Google) no se borra desde el panel.
- **Limpieza de datos vencidos (spec 031):** la pantalla `/limpieza` (menú **Aplicación › Limpieza de datos vencidos**) cuenta, por tipo, lo que ya pasó su plazo de conservación (constancias del aviso 5 años, pagos resueltos 5 años, capturas de Yape 90 días, documentos del chofer y dirección del vendedor 30 días tras rechazar o dar de baja, pedidos 1 año, reportes resueltos 6 meses, historial de acciones 2 años) **sin mostrar ningún dato de los vecinos**, y borra por lotes (`src/limpieza/`: `plazos.js` puro con pruebas, `repositorio.js`). Cada lote es UNA transacción con su entrada `limpieza_vencidos` (`uidAfectado` vacío, resumen «tipo: N borrados»); pide confirmación con la cantidad y, si el servidor rechaza un lote, lo dice y **no sigue con los demás**. El corte de fechas del panel es solo para contar (lleva un día de margen): al borrar decide el servidor. Las reglas de la limpieza son del **paso B** (la candidata de Seguridad): con el paso A la pantalla cuenta pero el servidor no deja borrar. Lotes de hasta 400; los de choferes y vendedores, de 15 (las reglas leen la solicitud padre de cada documento y una operación admite unas 20 lecturas). El Resumen avisa «Hay datos que ya pasaron su plazo; bórralos en Limpieza» cuando hay algo vencido.
- **Imágenes (módulo `src/imagenes/`):** las imágenes de noticias, obras, banners, anuncios, productos y publicaciones van fuera del documento principal (`…/imagenes/{id}` = `{version, data}`; el principal lleva `imagenesVersion` y `numImagenes`). La versión es los 16 primeros hex del SHA-256 de las cadenas base64 unidas con `|` (vectores de prueba compartidos con la app). La caché de imágenes del panel vive solo en la memoria de la sesión.
