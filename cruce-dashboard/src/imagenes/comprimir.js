// Spec 022 · prepara en el navegador la miniatura y la imagen completa de una foto elegida (canvas). Solo navegador: no se ejecuta al importar.
// Miniatura ≈ 200 px, JPEG ~60 %, ≤ 15 000 caracteres; completa ≤ 300 000 (lado mayor 800 px, calidad bajando). Base64 SIN prefijo.
import { TOPE_COMPLETA, TOPE_MINIATURA, quitarPrefijo } from './contrato.js';

const cargarImagen = (archivo) => new Promise((ok, falla) => {
  const url = URL.createObjectURL(archivo);
  const i = new Image();
  i.onload = () => { URL.revokeObjectURL(url); ok(i); };
  i.onerror = () => { URL.revokeObjectURL(url); falla(new Error('No se pudo leer la imagen. Elige un archivo PNG o JPG.')); };
  i.src = url;
});

const dibujar = (img, lado) => {
  const escala = Math.min(1, lado / Math.max(img.width, img.height));
  const ancho = Math.max(1, Math.round(img.width * escala));
  const alto = Math.max(1, Math.round(img.height * escala));
  const lienzo = document.createElement('canvas');
  lienzo.width = ancho;
  lienzo.height = alto;
  const ctx = lienzo.getContext('2d');
  ctx.fillStyle = '#fff'; // un PNG transparente se vería negro en JPEG
  ctx.fillRect(0, 0, ancho, alto);
  ctx.drawImage(img, 0, 0, ancho, alto);
  return lienzo;
};

const hastaTope = (img, tope, lados, calidades) => {
  for (const lado of lados) {
    const lienzo = dibujar(img, lado);
    for (const calidad of calidades) {
      const base64 = quitarPrefijo(lienzo.toDataURL('image/jpeg', calidad));
      if (base64.length <= tope) return base64;
    }
  }
  return null;
};

/**
 * De un archivo de imagen saca `{ mini, completa }` (base64 sin prefijo) que respetan los topes del contrato.
 * Lanza un Error en español si no cabe (foto demasiado grande o ilegible).
 */
export const prepararImagenes = async (archivo) => {
  const img = await cargarImagen(archivo);
  const completa = hastaTope(img, TOPE_COMPLETA, [800, 640, 512, 400], [0.7, 0.6, 0.5, 0.4]);
  const mini = hastaTope(img, TOPE_MINIATURA, [200, 160, 128, 96], [0.6, 0.5, 0.4, 0.3]);
  if (!completa || !mini) throw new Error('La foto es demasiado pesada para guardarla. Elige otra más pequeña.');
  return { mini, completa };
};

/** Igual que `prepararImagenes` pero desde una foto ya guardada en base64 (con o sin prefijo), p. ej. la de una solicitud de publicidad. */
export const prepararDesdeBase64 = async (base64) => {
  const limpio = quitarPrefijo(base64).replace(/\s/g, '');
  let binario;
  try { binario = atob(limpio); } catch { throw new Error('La imagen de la solicitud no se puede leer.'); }
  const bytes = new Uint8Array(binario.length);
  for (let i = 0; i < binario.length; i += 1) bytes[i] = binario.charCodeAt(i);
  return prepararImagenes(new Blob([bytes], { type: 'image/jpeg' }));
};
