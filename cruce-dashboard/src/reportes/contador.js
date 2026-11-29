// Spec 025 · contador de reportes nuevos del menú. Módulo PURO.

export const RECONTAR_CADA_MS = 5 * 60 * 1000;

/** Texto de la insignia: vacío si no hay (o no se pudo contar), el número hasta 99 y «99+» desde 100. */
export const textoDeContador = (n) => {
  if (!Number.isInteger(n) || n <= 0) return '';
  return n >= 100 ? '99+' : String(n);
};

/** Texto para lectores de pantalla: «3 reportes nuevos». */
export const textoAccesibleDeContador = (n) => {
  if (!Number.isInteger(n) || n <= 0) return '';
  return n === 1 ? '1 reporte nuevo' : `${n >= 100 ? 'Más de 99' : n} reportes nuevos`;
};

/** ¿Pasaron al menos 5 minutos desde la última cuenta? (al volver a la pestaña del navegador). Sin cuenta previa, sí. */
export const debeRecontar = (ultimaMs, ahoraMs) => !ultimaMs || ahoraMs < ultimaMs || ahoraMs - ultimaMs >= RECONTAR_CADA_MS;
