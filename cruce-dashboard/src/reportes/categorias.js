// Spec 025 · categorías de un reporte (contrato: sdd/specs/025-reportes-de-problemas/plan-seguridad.md §1.1; decisión 0018 §4).
// Módulo PURO. Los códigos van en minúscula y sin tildes (es lo que aceptan las reglas); aquí se traducen al español para el administrador.

export const CATEGORIAS = [
  { codigo: 'instalacion_actualizacion', etiqueta: 'Instalación o actualización' },
  { codigo: 'iniciar_sesion', etiqueta: 'Iniciar sesión' },
  { codigo: 'membresia', etiqueta: 'Membresía' },
  { codigo: 'tienda', etiqueta: 'Tienda' },
  { codigo: 'itaxi', etiqueta: 'iTaxi' },
  { codigo: 'comunidad', etiqueta: 'Comunidad' },
  { codigo: 'otra', etiqueta: 'Otra' },
];

export const CODIGOS_CATEGORIA = CATEGORIAS.map((c) => c.codigo);

/** Nombre en español de una categoría; un código que no es del contrato se muestra como «Otra». */
export const etiquetaDeCategoria = (codigo) => CATEGORIAS.find((c) => c.codigo === codigo)?.etiqueta ?? 'Otra';
