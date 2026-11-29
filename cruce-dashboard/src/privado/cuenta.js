// Spec 026 · lo que el administrador hace con la cuenta de un vecino: «Corregir teléfono» y «Liberar DNI». Módulo PURO (sin Firebase).
// Contrato (sdd/specs/026-registro-con-google/spec.md «Contrato de campos» §3 y §4):
//   · Corregir teléfono = `update` de `users/{uid}/privado/datos` con SOLO `telefono` (9 dígitos que empiezan por 9; declarado, no verificado).
//   · Liberar DNI = `delete` de `dnis/{dni}` (8 dígitos) tras comprobar a la persona. Solo el admin lee y borra esos documentos.
import { validarCelular } from '../directorio/validacion.js';

export const LEYENDA_TELEFONO = 'declarado, no verificado';

/** Teléfono escrito por el administrador → `{ ok, valor }` normalizado (sin espacios ni guiones) o `{ ok: false, error }` en español. */
export const validarTelefonoDeclarado = (valor) => validarCelular(valor);

/** Los campos del `update` de «Corregir teléfono»: SOLO `telefono`. */
export const cambioDeTelefono = (telefono) => ({ telefono });

/** DNI de 8 dígitos (el id de `dnis/{dni}`). */
export const esDniValido = (dni) => typeof dni === 'string' && /^[0-9]{8}$/.test(dni);

/** ¿Tiene sentido ofrecer «Liberar DNI» a este vecino? (hay un DNI de 8 dígitos leído de sus datos privados). */
export const puedeLiberarDni = (usuario) => esDniValido(usuario?.dni);

/** Texto del teléfono en las tablas: el número y la leyenda, o «N/A». */
export const textoDeTelefono = (telefono) => (telefono ? `${telefono} (${LEYENDA_TELEFONO})` : 'N/A');
