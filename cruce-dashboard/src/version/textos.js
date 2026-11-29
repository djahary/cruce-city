// Spec 024 · textos de la vista previa. Los TEXTOS REALES viven en Android: `app/src/main/res/values/strings.xml`, prefijo `actualizacion_`
// (decisión 0017 §6; solo lectura desde aquí). Este módulo PURO los extrae de ese XML para que la maqueta del panel y su prueba no se desfasen.

/** Texto de un `<string>` de Android → texto real (escapes de barra, entidades XML y CDATA). */
const desescapar = (t) => t
  .replace(/^<!\[CDATA\[([\s\S]*)\]\]>$/, '$1')
  .replace(/\\(n|t|'|"|@|\?|\\)/g, (_, c) => (c === 'n' ? '\n' : c === 't' ? '\t' : c))
  .replace(/&lt;/g, '<')
  .replace(/&gt;/g, '>')
  .replace(/&quot;/g, '"')
  .replace(/&apos;/g, "'")
  .replace(/&amp;/g, '&');

/** `strings.xml` (texto) → `{ nombre: texto }` de los recursos `<string>` cuyo `name` empieza por `prefijo` (por omisión `actualizacion_`). */
export const leerStringsAndroid = (xml, prefijo = 'actualizacion_') => {
  const salida = {};
  const sinComentarios = String(xml ?? '').replace(/<!--[\s\S]*?-->/g, '');
  for (const m of sinComentarios.matchAll(/<string\s+([^>]*?)>([\s\S]*?)<\/string>/g)) {
    const nombre = /name="([^"]+)"/.exec(m[1])?.[1];
    if (nombre && nombre.startsWith(prefijo)) salida[nombre] = desescapar(m[2].trim());
  }
  return salida;
};

/** Plantilla de Android (`%1$s`, `%2$s`, `%s`, `%1$d`, `%%`) rellenada con `args`. */
export const formatearTexto = (plantilla, ...args) => {
  let siguiente = 0;
  return String(plantilla).replace(/%%|%(?:(\d+)\$)?[sd]/g, (m, n) => (m === '%%' ? '%' : String(args[(n ? Number(n) : ++siguiente) - 1] ?? '')));
};

/**
 * Qué texto necesita la maqueta (clave lógica → nombre del recurso en `strings.xml`).
 * Los nombres son los de la lista de Android (`sdd/specs/024-actualizacion-propia/plan.md` §10, decisión 0017 §6).
 * Si Android renombra alguno, la prueba contra el `strings.xml` real falla y dice cuál falta.
 */
export const CLAVES_VISTA_PREVIA = {
  tituloOpcional: 'actualizacion_titulo_opcional',
  tituloObligatoria: 'actualizacion_titulo_obligatoria',
  versionYPeso: 'actualizacion_version_tamano',
  avisoObligatoria: 'actualizacion_aviso_obligatoria',
  botonActualizar: 'actualizacion_boton_actualizar',
  botonMasTarde: 'actualizacion_boton_mas_tarde',
  botonComoInstalar: 'actualizacion_boton_como_instalar',
  botonCerrarSesion: 'actualizacion_boton_cerrar_sesion',
};

/** `{ textos, faltan }`: los textos de la vista previa leídos del mapa de `leerStringsAndroid`, y los recursos que no están. */
export const textosVistaPrevia = (mapa, claves = CLAVES_VISTA_PREVIA) => {
  const textos = {};
  const faltan = [];
  for (const [logica, recurso] of Object.entries(claves)) {
    if (typeof mapa?.[recurso] === 'string') textos[logica] = mapa[recurso];
    else faltan.push(recurso);
  }
  return { textos, faltan };
};
