// Acceso a Firestore del Directorio (spec 018). Contrato de datos (plan-admin-movil.md §2), todos los campos son texto:
//   autoridades/{id}  →  cargo, nombreApellido y, OPCIONAL (decisión 0033), celular (si no hay número el campo no existe; nunca "")
//   lideres/{id}      →  calle, nombreApellido, celular
// Reglas del contrato: crear con addDoc (solo esos campos), editar con updateDoc de esos campos (nunca setDoc, para no
// borrar campos que otro cliente agregue), eliminar con deleteDoc. Sin campo `orden`: cada cliente ordena en pantalla.
// Cada escritura se resuelve SOLO cuando el servidor la confirmó; si falla, lanza un Error con mensaje en español sencillo.
import { addDoc, collection, deleteDoc, deleteField, doc, onSnapshot, updateDoc } from 'firebase/firestore';
import { db } from '../firebase/config';

export const CAMPOS = {
  autoridades: ['cargo', 'nombreApellido', 'celular'],
  lideres: ['calle', 'nombreApellido', 'celular'],
};

// Campos que pueden faltar: al crear no se mandan; al editar, si quedan vacíos se QUITAN con deleteField() (nunca se guarda "").
export const OPCIONALES = { autoridades: ['celular'], lideres: [] };

const aTexto = (v) => (typeof v === 'string' ? v : '');

// Solo se leen los campos del contrato (más el id); cualquier otro campo del documento se ignora.
const leer = (clave, d) => {
  const datos = d.data();
  return CAMPOS[clave].reduce((m, c) => ({ ...m, [c]: aTexto(datos[c]) }), { id: d.id });
};

// Solo viajan al servidor los campos del contrato, sin importar qué más traiga el objeto.
// `quitar` = estamos editando: un campo opcional vacío se borra del documento; al crear simplemente no se manda.
export const soloContrato = (clave, valores, quitar = false) =>
  CAMPOS[clave].reduce((m, c) => {
    if (OPCIONALES[clave].includes(c) && (valores[c] === undefined || valores[c] === '')) return quitar ? { ...m, [c]: deleteField() } : m;
    return { ...m, [c]: valores[c] };
  }, {});

/** Mensaje en español sencillo (sin jerga ni el texto técnico de Firebase). */
export const mensajeDeError = (error) => {
  switch (error?.code) {
    case 'permission-denied':
      return 'No tienes permiso para hacer este cambio. Entra con una cuenta de administrador.';
    case 'not-found':
      return 'Este contacto ya no existe: alguien lo eliminó. Cierra esta ventana y revisa la lista.';
    case 'unavailable':
    case 'deadline-exceeded':
      return 'No hay conexión con el servidor. Revisa tu internet e inténtalo otra vez.';
    default:
      return 'No se pudo completar la acción. Inténtalo otra vez.';
  }
};

const conMensaje = (error) => Object.assign(new Error(mensajeDeError(error)), { causa: error });

/**
 * Escucha una colección en vivo (un cambio hecho desde el móvil aparece sin recargar).
 * Devuelve la función para dejar de escuchar.
 */
export const escuchar = (clave, alDatos, alError) =>
  onSnapshot(
    collection(db, clave),
    (snap) => alDatos(snap.docs.map((d) => leer(clave, d))),
    alError,
  );

export const crear = async (clave, valores) => {
  try {
    await addDoc(collection(db, clave), soloContrato(clave, valores));
  } catch (e) {
    throw conMensaje(e);
  }
};

export const actualizar = async (clave, id, valores) => {
  try {
    await updateDoc(doc(db, clave, id), soloContrato(clave, valores, true));
  } catch (e) {
    throw conMensaje(e);
  }
};

export const eliminar = async (clave, id) => {
  try {
    await deleteDoc(doc(db, clave, id));
  } catch (e) {
    throw conMensaje(e);
  }
};
