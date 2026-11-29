// Spec 025 · filtros de la bandeja → descriptor de consulta. Módulo PURO (el repositorio lo traduce a `where`/`orderBy` de Firestore).
// Siempre se ordena por `creadoEn` descendente. Filtrar pide un índice compuesto (plan-web.md §3.2; los añade Seguridad).
import { etiquetaDeEstado } from './estados.js';
import { CODIGOS_CATEGORIA } from './categorias.js';

export const PESTANAS = [
  { id: 'nuevo', texto: 'Nuevos' },
  { id: 'visto', texto: 'Vistos' },
  { id: 'resuelto', texto: 'Resueltos' },
  { id: 'todos', texto: 'Todos' },
];

export const FILTROS_INICIALES = { estado: 'nuevo', categoria: 'todas' };

/** `{ estado, categoria }` (`'todos'` / `'todas'` = sin filtro) → `{ donde: [[campo, valor]…], orden, indice }`. */
export const consultaDe = ({ estado = 'todos', categoria = 'todas' } = {}) => {
  const donde = [];
  const campos = [];
  if (['nuevo', 'visto', 'resuelto'].includes(estado)) { donde.push(['estado', estado]); campos.push('estado'); }
  if (CODIGOS_CATEGORIA.includes(categoria)) { donde.push(['categoria', categoria]); campos.push('categoria'); }
  return { donde, orden: ['creadoEn', 'desc'], indice: campos.length ? `${campos.join(' + ')} + creadoEn` : null };
};

/** Mensaje cuando no hay reportes con esos filtros. */
export const mensajeVacio = ({ estado = 'todos', categoria = 'todas' } = {}) => {
  const conCategoria = CODIGOS_CATEGORIA.includes(categoria);
  if (estado === 'nuevo') return conCategoria ? 'No hay reportes nuevos de esa categoría.' : 'No hay reportes nuevos.';
  if (estado === 'visto' || estado === 'resuelto') return `No hay reportes ${etiquetaDeEstado(estado).toLowerCase()}s${conCategoria ? ' de esa categoría' : ''}.`;
  return conCategoria ? 'Todavía no hay reportes de esa categoría.' : 'Todavía no hay reportes.';
};
