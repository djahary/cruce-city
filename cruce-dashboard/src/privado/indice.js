// Spec 010 · datos personales fuera del perfil público.
// Módulo puro (sin Firebase) para poder probarlo con `node --test`.
//
// Contrato (sdd/specs/010-privacidad-datos/spec.md, secciones 2 y 3):
//   users/{uid}/privado/datos                          → { dni, telefono }          (solo dueño y admin)
//   solicitudes_chofer/{uid}/documentos/identidad      → { dni, fotoDni, fotoLicencia }

export const ID_DATOS = 'datos';

const texto = (v) => (typeof v === 'string' ? v : '');

/**
 * Recibe los documentos que devuelve `collectionGroup('privado')` ya reducidos a { uid, id, data }
 * (uid = id del vecino dueño = `doc.ref.parent.parent.id`) y devuelve { [uid]: { dni, telefono } }.
 * Ignora cualquier documento de `privado` que no se llame `datos` y los campos que no sean texto.
 */
export const indexarPrivados = (entradas) => {
  const porUid = {};
  for (const e of entradas || []) {
    if (!e || e.id !== ID_DATOS || !e.uid) continue;
    porUid[e.uid] = { dni: texto(e.data?.dni), telefono: texto(e.data?.telefono) };
  }
  return porUid;
};

/** Une el perfil público con sus datos privados. Si no hay datos privados, dni y telefono quedan vacíos. */
export const unirConPrivados = (usuarios, privados) =>
  (usuarios || []).map((u) => ({
    ...u,
    dni: privados?.[u.id]?.dni || '',
    telefono: privados?.[u.id]?.telefono || '',
  }));

/** Devuelve { dni, fotoDni, fotoLicencia } solo con los campos del contrato, o null si el documento no existe. */
export const leerIdentidad = (data) => {
  if (!data) return null;
  return { dni: texto(data.dni), fotoDni: texto(data.fotoDni), fotoLicencia: texto(data.fotoLicencia) };
};

/** ¿Están las dos fotos? (para decidir si se puede aprobar a un chofer). */
export const identidadCompleta = (identidad) =>
  !!identidad && identidad.dni !== '' && identidad.fotoDni !== '' && identidad.fotoLicencia !== '';
