// Spec 023 · validación de lo que escribe el administrador. Módulo PURO, con pruebas (`validacion.test.js`).
// Mismas reglas que firestore.rules: operación de 8 dígitos como TEXTO, código CC-XXXXX, QR/captura ≤ 300 000 caracteres.
// «Sin números de teléfono en ningún lado» (spec 023): ningún texto libre puede llevar 9 o más dígitos seguidos.
import { medianocheLima } from './vigencia.js';

export const TOPE_IMAGEN = 300000;
export const LIMITES = {
  nombre: { min: 2, max: 80 },
  instrucciones: { max: 500 },
  motivo: { min: 3, max: 200 },
  dias: { max: 365 },
  precio: { max: 9999.99 },
  duracionDias: { min: 1, max: 365 },
  graciaDias: { min: 0, max: 30 },
  diasGratisNuevas: { min: 0, max: 90 },
};

/** `true` si el texto NO contiene un número de teléfono (9 o más dígitos seguidos, ignorando espacios y guiones). */
export const sinTelefono = (texto) => !/\d{9,}/.test(String(texto ?? '').replace(/[\s-]/g, ''));

/** Operación de Yape: exactamente 8 dígitos, como texto (conserva los ceros a la izquierda). */
export const validarOperacion = (v) => typeof v === 'string' && /^[0-9]{8}$/.test(v);

/** Código de referencia: `CC-` + 5 mayúsculas o dígitos. */
export const validarCodigo = (v) => typeof v === 'string' && /^CC-[A-Z0-9]{5}$/.test(v);

const textoEntre = (valor, nombre, { min, max }) => {
  const t = String(valor ?? '').trim();
  if (t === '') return { ok: false, error: `Escribe ${nombre}.` };
  if (t.length < min) return { ok: false, error: `${nombre[0].toUpperCase()}${nombre.slice(1)} debe tener al menos ${min} letras.` };
  if (t.length > max) return { ok: false, error: `${nombre[0].toUpperCase()}${nombre.slice(1)} no puede pasar de ${max} letras.` };
  return { ok: true, valor: t };
};

/** Motivo de un rechazo o de un ajuste: 3 a 200 caracteres. */
export const validarMotivo = (valor) => {
  const r = textoEntre(valor, 'el motivo', LIMITES.motivo);
  if (r.ok && !sinTelefono(r.valor)) return { ok: false, error: 'No escribas números de teléfono en el motivo.' };
  return r;
};

/** Número con hasta 2 decimales; acepta coma. Devuelve { ok, valor } o { ok:false, error }. */
const numero = (valor, nombre, { min = 0, max }, decimales) => {
  const t = String(valor ?? '').trim().replace(',', '.');
  if (t === '') return { ok: false, error: `Escribe ${nombre}.` };
  if (!/^\d+(\.\d+)?$/.test(t)) return { ok: false, error: `${nombre[0].toUpperCase()}${nombre.slice(1)} debe ser un número.` };
  const n = Number(t);
  if (!decimales && !Number.isInteger(n)) return { ok: false, error: `${nombre[0].toUpperCase()}${nombre.slice(1)} debe ser un número entero.` };
  if (decimales && /\.\d{3,}$/.test(t)) return { ok: false, error: `${nombre[0].toUpperCase()}${nombre.slice(1)} admite hasta 2 decimales.` };
  if (n < min) return { ok: false, error: `${nombre[0].toUpperCase()}${nombre.slice(1)} no puede ser menor que ${min}.` };
  if (n > max) return { ok: false, error: `${nombre[0].toUpperCase()}${nombre.slice(1)} no puede pasar de ${max}.` };
  return { ok: true, valor: n };
};

/**
 * Formulario de configuración (valores en texto, como salen de los campos) →
 * { ok, errores, config: appConfig/membresia, cobro: membresia_cobro/actual }.
 * `cobroDesde` va como milisegundos (medianoche de Lima); el repositorio lo convierte a Timestamp.
 */
export const validarConfig = (f) => {
  const errores = {};
  const marca = (campo, r) => { if (!r.ok) errores[campo] = r.error; return r; };

  const cobroDesde = medianocheLima(f.cobroDesde);
  if (cobroDesde === null) errores.cobroDesde = 'Elige una fecha de inicio del cobro.';
  const pT = marca('precioTienda', numero(f.precioTienda, 'el precio de la tienda', { max: LIMITES.precio.max }, true));
  const pX = marca('precioTaxi', numero(f.precioTaxi, 'el precio del taxi', { max: LIMITES.precio.max }, true));
  const dur = marca('duracionDias', numero(f.duracionDias, 'la duración', LIMITES.duracionDias, false));
  const gra = marca('graciaDias', numero(f.graciaDias, 'los días de gracia', LIMITES.graciaDias, false));
  const gratis = marca('diasGratisNuevas', numero(f.diasGratisNuevas, 'los días gratis de las cuentas nuevas', LIMITES.diasGratisNuevas, false));
  const ben = marca('beneficiario', textoEntre(f.beneficiario, 'el nombre del beneficiario', LIMITES.nombre));
  if (ben.ok && !sinTelefono(ben.valor)) errores.beneficiario = 'No escribas números de teléfono. Usa solo el nombre.';
  const instr = String(f.instrucciones ?? '').trim();
  if (instr.length > LIMITES.instrucciones.max) errores.instrucciones = `Las instrucciones no pueden pasar de ${LIMITES.instrucciones.max} letras.`;
  else if (!sinTelefono(instr)) errores.instrucciones = 'No escribas números de teléfono en las instrucciones.';

  const qr = String(f.qrYape ?? '');
  if (qr.length > TOPE_IMAGEN) errores.qrYape = 'El QR pesa demasiado. Sube una imagen más pequeña.';
  else if (f.habilitada === true && qr === '') errores.qrYape = 'Sube el QR de Yape antes de encender el cobro.';

  if (Object.keys(errores).length) return { ok: false, errores };
  return {
    ok: true,
    errores: {},
    config: {
      habilitada: f.habilitada === true,
      cobroDesde,
      precioTienda: pT.valor,
      precioTaxi: pX.valor,
      duracionDias: dur.valor,
      graciaDias: gra.valor,
      diasGratisNuevas: gratis.valor,
    },
    cobro: { qrYape: qr, beneficiario: ben.valor, instrucciones: instr },
  };
};

/** Ajuste manual: días enteros distintos de 0 (−365 a 365) y motivo de 3 a 200 letras. */
export const validarAjuste = ({ dias, motivo }) => {
  const errores = {};
  const t = String(dias ?? '').trim();
  let n = NaN;
  if (t === '') errores.dias = 'Escribe cuántos días sumar o restar.';
  else if (!/^-?\d+$/.test(t)) errores.dias = 'Los días deben ser un número entero (usa el signo − para restar).';
  else {
    n = Number(t);
    if (n === 0) errores.dias = 'Los días no pueden ser 0.';
    else if (Math.abs(n) > LIMITES.dias.max) errores.dias = `No puedes ajustar más de ${LIMITES.dias.max} días a la vez.`;
  }
  const m = validarMotivo(motivo);
  if (!m.ok) errores.motivo = m.error;
  if (Object.keys(errores).length) return { ok: false, errores };
  return { ok: true, errores: {}, dias: n, motivo: m.valor };
};
