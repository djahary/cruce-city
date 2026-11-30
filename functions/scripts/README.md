# Scripts de administración (functions/scripts)

## `set-admin.js` — crear el primer administrador

Los paneles (web y móvil) solo dejan entrar a usuarios con el *custom claim* `admin: true`,
y las reglas de Firestore (`firestore.rules`) exigen ese mismo claim para escribir contenido.

### Pasos (los hace el dueño del proyecto)
1. **Firebase Console → Authentication → Agregar usuario**: un correo real y una contraseña fuerte
   que solo tú conozcas. (No reutilices las credenciales de demostración que tenía el login simulado.)
2. Autenticarte para el script (una sola vez por equipo): `gcloud auth application-default login`
   (o define `GOOGLE_APPLICATION_CREDENTIALS` con una clave de servicio guardada **fuera** del proyecto).
3. Desde `functions/`:
   ```
   node scripts/set-admin.js tu-correo@ejemplo.com
   node scripts/set-admin.js 12345678      # un DNI de 8 dígitos equivale a 12345678@cruceapp.pe
   ```
   Te pedirá escribir `SI` porque modifica el proyecto real. Para quitar el permiso: añade `--revoke`.
4. El admin debe **cerrar sesión y volver a entrar** para que el claim llegue a su sesión.

En Claude Code puedes ejecutarlo con el prefijo `!`: `! node scripts/set-admin.js tu-correo@ejemplo.com`.

### Prueba sin tocar producción
`npm run test:rules` levanta los emuladores de Auth y Firestore y comprueba que el claim funciona
de punta a punta (usuario con claim escribe; usuario sin claim, no).

### Credenciales y proyecto de cuota
El script llama a la API REST de Identity Toolkit. Con credenciales de **usuario** (`gcloud auth application-default login`)
envía el encabezado `x-goog-user-project` (proyecto `crucecity`, o el de `GOOGLE_CLOUD_QUOTA_PROJECT`); con una clave de
servicio no lo necesita. Si ves "requires a quota project", ejecuta
`gcloud auth application-default set-quota-project crucecity`.

## `respaldo-firestore.js` — copia de respaldo local (sin pasar a Blaze)

El plan Spark **no** permite la exportación gestionada de Google (exige facturación). Este programa lee **toda** la base con una cuenta de servicio y la guarda como archivos de texto en tu computadora. Lo pide la obligación 4.8 del aviso de privacidad (copias semanales y comprobar que se recuperan); el procedimiento para el dueño está en `sdd/specs/020-salida-a-usuarios/documento-de-seguridad.md` §6.

```
# Respaldo de PRODUCCIÓN (solo lee): la llave llega por variable de entorno, fuera del repositorio
$env:GOOGLE_APPLICATION_CREDENTIALS = "D:\llaves\cuenta-de-servicio.json"     # PowerShell; nunca dentro del repo
node scripts/respaldo-firestore.js respaldar --destino=D:\respaldos --produccion --confirmo=SI

# Repartido en partes (ver «Cuánto cuesta» y el documento de seguridad §6): cada parte, un día distinto
node scripts/respaldo-firestore.js respaldar --destino=D:\respaldos --produccion --confirmo=SI --colecciones=<lista de la parte 1>

# Pruebas contra un emulador (nunca contra producción)
node scripts/respaldo-firestore.js respaldar  --destino=<carpeta fuera del repo>      # con FIRESTORE_EMULATOR_HOST definido
node scripts/respaldo-firestore.js restaurar  --desde=<carpeta del respaldo> [--vaciar]   # SOLO emulador
node scripts/respaldo-firestore.js comparar   --desde=<carpeta del respaldo>              # SOLO emulador; sale con 1 si algo difiere
```

**Reglas de seguridad (el programa se niega si no se cumplen):** el destino no puede estar dentro del repositorio; la llave solo entra por `GOOGLE_APPLICATION_CREDENTIALS`, tampoco puede estar dentro del repositorio y **ni su contenido ni su ruta se imprimen** (el proyecto se toma de la propia llave); contra producción **solo lee** y pide `--produccion --confirmo=SI`; `restaurar` y `comparar` exigen un emulador local (`FIRESTORE_EMULATOR_HOST`). Un archivo dañado (su SHA-256 no coincide con `manifiesto.json`) se rechaza **antes** de escribir nada.

**Qué guarda:** `respaldo-AAAAMMDD-HHMMSS/` con un `.ndjson` por colección de primer nivel (una línea por documento, con subcolecciones) y `manifiesto.json` (qué modo y qué colecciones, cuántos documentos, SHA-256 de cada archivo, lecturas estimadas). Fechas, puntos, referencias y bytes se guardan con una marca `{"__t": ...}` y vuelven iguales (`comparar` lo verifica documento por documento).

**Qué NO guarda:** las cuentas de Authentication (se recrean al volver a entrar; el permiso de admin se da de nuevo con `set-admin.js`). Límite conocido: un decimal sin parte fraccionaria (`5.0`) vuelve como entero (`5`).

### Cómo recorre la base (decisión 0030, punto 12)
- **Por omisión (`conocidas`):** lee las colecciones que **nombran las reglas** (`firestore.rules`, o `--reglas=<archivo>`) —también las que cuelgan de un comodín recursivo `/{path=**}/…`— y las de primer nivel que existan, **cada una con una consulta de grupo** (`collectionGroup`), de a 300. No pregunta a cada documento por sus subcolecciones, así que cuesta **≈ 1 lectura por documento** (+ ~1 por consulta y por colección). Las subcolecciones con **nombre comodín** (un patrón `{coleccion}/{docId}/{subcoleccion}/{id}`; el proyecto tuvo uno, el popup `store`, hasta la decisión 0034, y hoy **ninguna regla lo tiene**) no se pueden pedir por nombre: se recorren documento por documento, y ahí son pocos. Como la consulta de grupo no depende del documento padre, **también encuentra lo que cuelga de un padre que nunca se creó** (por ejemplo `chats/x/messages/*`).
- **Lo que podría perderse:** una subcolección que **ninguna regla nombre** (alguien la creó a mano o con una versión vieja de la app). Por eso existe **`--exhaustivo`** (pregunta a cada documento por sus subcolecciones: ≈ 2,5 lecturas por documento) y **`--fantasmas`** (exhaustivo y además visita los padres inexistentes: ≈ 3,6). Usa uno de los dos cuando haya duda, en un día de poco uso o contra el emulador.
- **`--colecciones=a,b` y `--sin-colecciones=a,b`:** leen solo esas colecciones (por **nombre, a cualquier profundidad**: `imagenes` trae las de productos, noticias, usuarios…) o todas menos esas. Sirven para **repartir el respaldo semanal en dos o tres días**: el día 1 `--colecciones=<parte 1>`, el día 2 `--colecciones=<parte 2>` y el día 3 `--sin-colecciones=<partes 1 y 2>` (así **lo que no esté en las listas cae solo en la última parte** y nada queda sin copiar). Las listas del proyecto están en el documento de seguridad §6. En los modos exhaustivos, las listas son nombres de colecciones de **primer nivel**.
- **No verificado en Firestore real:** que las consultas de grupo sin filtro ni orden **no pidan índice** (así dice la documentación, pero solo lo probé en el emulador). Si Google pidiera uno, el programa se detiene con un mensaje y usa `--exhaustivo`.

### Cuánto cuesta (lecturas de la cuota diaria de 50 000)
**Medido el 2026-11-29 en el emulador con la semilla de la forma nueva (105 documentos):** por omisión **159 lecturas** (106 de contenido + 4 de listar subcolecciones + 49 consultas = 1,51 por documento; las ~49 consultas son un costo fijo: una por colección conocida); `--exhaustivo` **263** (2,53 por documento); `--fantasmas` **374** (3,56). Repartido en tres partes: 64 + 61 + 36 = **161** (cada parte paga sus propias consultas). **Con miles de documentos el costo fijo se diluye y tiende a 1 por documento.** Por omisión y `--fantasmas` trajeron **exactamente los mismos 105 documentos**; `--exhaustivo` 104 (le falta el padre inexistente del popup). El modelo: **≈ 1 lectura por documento por omisión**; **≈ 2,5** con `--exhaustivo`; **≈ 3,6** con `--fantasmas` (la lista de ids se factura según la documentación de Google «como una lectura por consulta» y, para los documentos devueltos, **lo supongo igual a una lectura por documento**: peor caso, no confirmado).

| Documentos en la base | Por omisión (≈ 1,0/doc) | `--exhaustivo` (≈ 2,5/doc) | % de las 50 000 (por omisión / exhaustivo) |
|---|---|---|---|
| 1 000 | 1 000 | 2 500 | 2 % / 5 % |
| 5 000 | 5 000 | 12 500 | 10 % / 25 % |
| 14 000 | 14 000 | 35 000 | 28 % / 70 % |
| 40 000 | 40 000 | 100 000 | **80 %** / 200 % |

**Para 300 vecinos** (mi cálculo, no una medición: **10 000 a 15 000 documentos** al cabo de un año) el respaldo por omisión cuesta **10 000 a 15 000 lecturas**: cabe en un día (20 % a 30 % de la cuota), y **repartido en tres partes** gasta ~5 000 por día. Se vuelve un problema desde unos **40 000 documentos** (≈ 80 % de la cuota en un día): entonces, repartir en más partes o pasar a Blaze. Una vez al trimestre conviene correr `--exhaustivo` **sobre el emulador con la restauración de prueba**, no contra producción.

### Pruebas
`functions/test/respaldo.test.js` (se corre con `npm run test:rules:vivas` o `npm run test:rules`): codificación de todos los tipos, el lector de las reglas (con comodines y con las reglas reales), las negativas (destino en el repo, llave dentro del repo o inválida, sin emulador, emulador remoto, nunca imprime la llave), y la ida y vuelta en el emulador: costo ≈ 1 lectura por documento, más de una página, padre inexistente con colección conocida, subcolección comodín, subcolección que las reglas no nombran (solo la ven `--exhaustivo` y `--fantasmas`), tres partes que suman exactamente el respaldo completo, restaurar y comparar, un cambio detectado y un archivo dañado.

## `limpiar-produccion.js` — paso 4 de la 020: dejar la base en cero

Lo ejecuta el dueño, guiado por `sdd/specs/020-salida-a-usuarios/guia-paso-4.md`. **No toca reglas ni índices.** La llave de la cuenta de servicio llega **solo** por `GOOGLE_APPLICATION_CREDENTIALS`, debe estar **fuera del repositorio** y **no se imprime** (ni su ruta ni el id del proyecto: lo escribe el dueño).

```
node scripts/limpiar-produccion.js --inventario                     # por omisión; SOLO LEE: conteos por colección y por cuentas, sin datos personales
node scripts/limpiar-produccion.js --respaldo-antes --destino=<carpeta fuera del repo>     # solo respalda (completo, con --fantasmas)
node scripts/limpiar-produccion.js --borrar --confirmo=SI --proyecto=<id> [--respaldo-antes --destino=<carpeta>]
```

- **`--inventario`:** documentos por nombre de colección (primer nivel y dentro de otros documentos; recorre **toda** la base, también padres inexistentes y subcolecciones que las reglas no nombran) y, de las cuentas de Authentication, solo: total, con `admin`, sin correo, proveedor y **dominio** del correo. Cuesta ≈ 3,6 lecturas por documento.
- **`--borrar --confirmo=SI`:** exige `--proyecto=<id>` **igual al de la llave** (si no, se niega sin tocar nada), muestra el inventario y **pide escribir el id del proyecto** (otra cosa cancela). Borra Firestore en **lotes de 400** con pausa (`--pausa=<ms>`, 1500) y un **tope por corrida** (`--tope-dia=<n>`, 18 000; Spark permite 20 000 borrados al día): si no alcanza, sale con **código 4**, **no toca las cuentas** y se **repite el mismo comando al día siguiente**. Después borra **todas** las cuentas de Authentication y vuelve a hacer el inventario (debe dar cero).
- **`--respaldo-antes`:** corre `respaldo-firestore.js respaldar --fantasmas` a la carpeta indicada (que **no puede estar dentro del repositorio**). Si el respaldo falla, **no borra**. No incluye las cuentas de Authentication.
- **Códigos de salida:** 0 bien · 1 error inesperado · 2 se negó (no se cumplió una condición; no se tocó nada) · 4 faltó cuota (continúa mañana).
- **Pruebas** (`test/limpiar-produccion.test.js`, solo emulador): negativas (sin `--confirmo`, `--proyecto` distinto o ausente, id escrito mal o stdin cerrado, emulador apagado o remoto, llave inexistente/dentro del repo/inválida/de otro proyecto, nunca imprime la llave ni su id), inventario sin datos personales, borrar con tope y reanudar, en cero, y `--respaldo-antes` (si el respaldo falla, no borra). Probado además con la semilla completa (105 documentos y 11 cuentas): inventario → borrar → inventario en cero. **Nunca contra producción.**

## `set-admin.js --crear` — el administrador nuevo (paso 4 de la 020)

```
node scripts/set-admin.js tu-correo-real@gmail.com --crear --proyecto=<id>
```

Crea la cuenta (correo y contraseña) y le da el claim `admin`. Pide `SI`, tu nombre (solo para comprobar que la contraseña no lo contenga; no se guarda) y la **contraseña dos veces, sin eco** (no va por argumentos ni se imprime). **Se niega** con un DNI, con un correo inventado o de prueba (`@cruceapp.pe`, `@test.local`, `@example.com`…: no reciben correos y no se podría recuperar la contraseña), sin `--proyecto` (no usa uno por omisión) y con una contraseña floja: menos de 12 caracteres, menos de 3 tipos de carácter, solo números, 8 números seguidos (un DNI), caracteres repetidos, o que contenga tu nombre, la parte local del correo, «cruce», «admin», etc. Usa **la llave de la cuenta de servicio** (`GOOGLE_APPLICATION_CREDENTIALS`, fuera del repositorio, del mismo proyecto que `--proyecto`; nunca se imprime) con el **Admin SDK**, el mismo camino que el respaldo y la limpieza; **por eso la llave se borra DESPUÉS de crear el administrador y entrar a los paneles** (guía del paso 4). Contra un emulador no necesita llave. Para cambiar la contraseña después: consola → Authentication → Usuarios → ⋮ → «Restablecer contraseña» (te llega un correo, por eso el correo debe ser real). `set-admin.js correo --proyecto=<id>` (sin `--crear`) sigue dando el permiso a una cuenta que ya existe (el Plan B de la guía: la cuenta se crea a mano en la consola) y, si hay llave, exige que sea del mismo proyecto. Pruebas: `test/set-admin-crear.test.js` (emulador de Auth). **No probado contra el Google real** (sí lo está, en los pasos anteriores, el Admin SDK con la llave).
