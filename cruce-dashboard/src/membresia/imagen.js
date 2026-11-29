// Spec 023 · imágenes en base64 (QR de Yape y captura de la constancia). Contrato: base64 SIN prefijo `data:` (decisión 0015 §6);
// al leer se toleran los dos formatos. Las partes que usan el navegador (canvas) se añaden más abajo y no se ejecutan al importar.

/** Quita el prefijo `data:image/…;base64,` si lo trae. */
export const quitarPrefijo = (v) => String(v ?? '').replace(/^data:[^;,]*;base64,/, '');

/** Valor guardado (con o sin prefijo) → `src` de una imagen. Vacío si no hay nada. */
export const aSrc = (v) => {
  const s = String(v ?? '');
  if (s === '') return '';
  return s.startsWith('data:') ? s : `data:image/jpeg;base64,${s}`;
};

/**
 * Comprime una imagen elegida por el administrador hasta que su base64 (SIN prefijo) quepa en `tope` caracteres: prueba calidades
 * de mayor a menor y, si aún no cabe, reduce el tamaño un 20 % y repite. Solo navegador (usa canvas). Para un QR conviene mantener
 * la calidad alta, por eso empieza en 0,92. Devuelve { base64, ancho, alto, calidad } o lanza Error con un mensaje claro.
 */
export const comprimirHastaTope = async (archivo, tope, { maxLado = 800 } = {}) => {
  const url = URL.createObjectURL(archivo);
  try {
    const img = await new Promise((ok, falla) => {
      const i = new Image();
      i.onload = () => ok(i);
      i.onerror = () => falla(new Error('No se pudo leer la imagen. Elige un archivo PNG o JPG.'));
      i.src = url;
    });
    let lado = maxLado;
    for (let intento = 0; intento < 8; intento++) {
      const escala = Math.min(1, lado / Math.max(img.width, img.height));
      const ancho = Math.max(1, Math.round(img.width * escala));
      const alto = Math.max(1, Math.round(img.height * escala));
      const lienzo = document.createElement('canvas');
      lienzo.width = ancho;
      lienzo.height = alto;
      const ctx = lienzo.getContext('2d');
      ctx.fillStyle = '#fff'; // un PNG con fondo transparente se vería negro en JPEG
      ctx.fillRect(0, 0, ancho, alto);
      ctx.drawImage(img, 0, 0, ancho, alto);
      for (const calidad of [0.92, 0.85, 0.75, 0.65, 0.5]) {
        const base64 = quitarPrefijo(lienzo.toDataURL('image/jpeg', calidad));
        if (base64.length <= tope) return { base64, ancho, alto, calidad };
      }
      lado = Math.floor(lado * 0.8);
    }
    throw new Error('La imagen es demasiado pesada. Elige una más pequeña.');
  } finally {
    URL.revokeObjectURL(url);
  }
};
