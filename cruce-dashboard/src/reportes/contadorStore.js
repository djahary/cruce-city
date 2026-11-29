// Spec 025 · contador de reportes nuevos del menú, compartido entre el menú y la bandeja. Sin escucha permanente (sin `onSnapshot`):
// se cuenta al abrir el panel, al volver a la pestaña tras ≥ 5 minutos, con «Actualizar» y al cambiar un estado (se descuenta en pantalla).
// Si no se puede contar, el número queda en `null` y el menú no muestra nada (nunca un número inventado).
import { contarNuevos } from './repositorio';
import { debeRecontar } from './contador';

let estado = { n: null, ultimaMs: 0 };
const oyentes = new Set();
const emitir = () => oyentes.forEach((f) => f());

export const suscribir = (f) => { oyentes.add(f); return () => oyentes.delete(f); };
export const leerEstado = () => estado;

export const recontar = async () => {
  try { estado = { n: await contarNuevos(), ultimaMs: Date.now() }; } catch (error) {
    console.error('Error contando los reportes nuevos:', error);
    estado = { n: null, ultimaMs: Date.now() };
  }
  emitir();
};

/** Cuenta solo si no hay cuenta previa o pasaron ≥ 5 minutos. */
export const contarSiHaceFalta = () => (debeRecontar(estado.ultimaMs, Date.now()) ? recontar() : Promise.resolve());

/** Suma o resta en pantalla sin releer (p. ej. −1 al pasar un reporte de nuevo a visto). */
export const ajustar = (delta) => {
  if (estado.n === null) return;
  estado = { ...estado, n: Math.max(0, estado.n + delta) };
  emitir();
};

/** Al cerrar sesión: que otra cuenta no vea el número de la anterior. */
export const reiniciar = () => { estado = { n: null, ultimaMs: 0 }; emitir(); };
