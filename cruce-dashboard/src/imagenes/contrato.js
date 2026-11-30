// Spec 022 · imágenes fuera del documento principal. Módulo PURO (sin Firebase ni DOM).
// Contrato (fuente única): sdd/specs/022-miniaturas-y-salida-de-datos/plan-seguridad.md §2 y decisión 0026 (puntos 5, 6, 8 y 9):
//   subdocumento `…/imagenes/{id}` = exactamente { version, data }; `version` = 16 hex del SHA-256 (ver version.js);
//   el principal lleva `imagenesVersion` y `numImagenes` (las dos o ninguna) y el lote deja escritas `mini` y `1..n` (y no `n+1`).

export const TOPE_MINIATURA = 60000; // decisión 0032 (antes 15 000)
export const TOPE_COMPLETA = 300000;
export const PATRON_VERSION = /^[0-9a-f]{16}$/;
export const TOPE_URL = 500;

/** Documentos que el panel sube con imágenes. `campoUrl` = campo del principal donde solo vale una URL `https://` (o vacío). */
export const TIPOS = {
  noticias: { max: 1, campoUrl: 'imagenUrl', etiqueta: 'la noticia' },
  // Obras: el panel, la app y el panel móvil guardan la URL en `imageUrl` (las reglas protegen `imagenUrl`: pregunta abierta a Seguridad en la bitácora).
  obras: { max: 1, campoUrl: 'imageUrl', etiqueta: 'la obra' },
  promociones: { max: 1, campoUrl: 'imagen', etiqueta: 'el banner' },
  publicidad: { max: 1, campoUrl: 'imagen', etiqueta: 'el anuncio' },
  productos: { max: 3, campoUrl: null, etiqueta: 'el producto' },
  publicaciones: { max: 3, campoUrl: 'imagenUrl', etiqueta: 'la publicación' },
};

export const CAMPOS_PRINCIPAL = ['imagenesVersion', 'numImagenes'];

/** Ids de subdocumentos que admite un tipo: `mini`, `1`…`max`. Un tipo desconocido no admite ninguno. */
export const idsDe = (tipo) => (TIPOS[tipo] ? ['mini', ...Array.from({ length: TIPOS[tipo].max }, (_, i) => String(i + 1))] : []);

/** ¿Es una URL remota que aceptan las reglas? (`https://`, sin espacios, ≤ 500). */
export const esUrlRemota = (s) => typeof s === 'string' && s.length <= TOPE_URL && /^https:\/\/[^ ]+$/.test(s);

const PREFIJO = /^data:image\/[a-z+.-]+;base64,/i;

/** Quita el prefijo `data:image/…;base64,` (las reglas y la app guardan el base64 SIN prefijo). */
export const quitarPrefijo = (valor) => String(valor ?? '').trim().replace(PREFIJO, '');

/** ¿Es una cadena base64 «de verdad» (alfabeto estándar o de URL, con relleno `=` al final)? */
export const esBase64 = (s) => typeof s === 'string' && s.length > 0 && /^[A-Za-z0-9+/_-]+={0,2}$/.test(s);
