// Convierte lo que escribe la persona en el correo con el que se inicia sesión (spec 009, S2).
// Igual que LoginViewModel.kt de la app de vecinos: un DNI de 8 dígitos se vuelve DNI@cruceapp.pe;
// un correo normal se deja tal cual. Función pura, sin dependencias.
export const DOMINIO_DNI = 'cruceapp.pe';

/** @returns {{correo: string} | {error: string}} */
export function aCorreo(entrada) {
  const valor = String(entrada ?? '').trim();
  if (!valor) return { error: 'Escribe tu DNI o tu correo.' };
  if (/^\d+$/.test(valor)) {
    return valor.length === 8
      ? { correo: `${valor}@${DOMINIO_DNI}` }
      : { error: 'El DNI debe tener exactamente 8 dígitos.' };
  }
  if (!/^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(valor)) {
    return { error: 'Escribe un DNI de 8 dígitos o un correo válido.' };
  }
  return { correo: valor };
}
