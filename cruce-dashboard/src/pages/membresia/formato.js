// Formato de lo que se muestra en la pantalla Membresías.
import { ROLES } from '../../membresia/vigencia';

export const soles = (n) => `S/ ${Number(n || 0).toFixed(2)}`;
export const rolTexto = (rol) => ROLES[rol] || rol || '—';
