// Validación del Directorio (spec 018). Misma tabla que el admin móvil (plan-admin-movil.md §2, decisión 0012):
//   cargo, calle, nombreApellido → obligatorio, sin espacios sobrantes (trim), 2–80 caracteres
//   celular (líder)              → obligatorio, 9 dígitos y empieza por 9 (celular de Perú)
//   celular (autoridad)          → OPCIONAL (decisión 0033): vacío = sin campo (no se guarda ""); si se escribe, la misma regla de 9 dígitos con 9
// Se normaliza ANTES de guardar: trim en los textos; sin espacios ni guiones en el celular.
// Módulo puro: sin React ni Firebase, para poder probarlo con `npm test`.

export const LARGO_MIN = 2;
export const LARGO_MAX = 80;

/** Quita espacios y guiones del teléfono. No toca nada más (letras y signos se rechazan al validar). */
export const normalizarCelular = (valor) => String(valor ?? '').replace(/[\s-]/g, '');

/** Valida un texto libre. `nombre` es el sustantivo para el mensaje: "el cargo", "la calle", "el nombre". */
export const validarTexto = (valor, nombre) => {
  const limpio = String(valor ?? '').trim();
  if (limpio === '') return { ok: false, error: `Escribe ${nombre}.` };
  if (limpio.length < LARGO_MIN) return { ok: false, error: `Escribe al menos ${LARGO_MIN} letras.` };
  if (limpio.length > LARGO_MAX) return { ok: false, error: `Usa como máximo ${LARGO_MAX} letras.` };
  return { ok: true, valor: limpio };
};

/** Celular de 9 dígitos que empieza por 9. Devuelve el número ya normalizado. */
export const validarCelular = (valor) => {
  const limpio = normalizarCelular(valor);
  if (limpio === '') return { ok: false, error: 'Escribe el número de celular.' };
  if (!/^\d+$/.test(limpio)) return { ok: false, error: 'Usa solo números, sin letras ni signos.' };
  if (limpio.length !== 9) return { ok: false, error: 'El celular debe tener 9 números.' };
  if (limpio[0] !== '9') return { ok: false, error: 'El celular debe empezar con 9.' };
  return { ok: true, valor: limpio };
};

/** Celular opcional (autoridades): vacío → `{ ok: true, valor: undefined }` (sin campo); si hay algo, debe cumplir `validarCelular`. */
export const validarCelularOpcional = (valor) => (normalizarCelular(valor) === '' ? { ok: true, valor: undefined } : validarCelular(valor));

// Une los resultados de cada campo: { ok, valores (solo los campos del contrato, normalizados), errores }.
const unir = (resultados) => {
  const valores = {};
  const errores = {};
  for (const [campo, r] of Object.entries(resultados)) {
    if (r.ok) { if (r.valor !== undefined) valores[campo] = r.valor; }
    else errores[campo] = r.error;
  }
  return { ok: Object.keys(errores).length === 0, valores, errores };
};

/** autoridades/{id} → { cargo, nombreApellido } y, solo si se escribió, { celular } (opcional, decisión 0033) */
export const validarAutoridad = (datos) =>
  unir({
    cargo: validarTexto(datos?.cargo, 'el cargo'),
    nombreApellido: validarTexto(datos?.nombreApellido, 'el nombre y apellido'),
    celular: validarCelularOpcional(datos?.celular),
  });

/** lideres/{id} → { calle, nombreApellido, celular } */
export const validarLider = (datos) =>
  unir({
    calle: validarTexto(datos?.calle, 'la calle o sector'),
    nombreApellido: validarTexto(datos?.nombreApellido, 'el nombre y apellido'),
    celular: validarCelular(datos?.celular),
  });
