import { useEffect, useState } from 'react';
import { leerDireccionDeSolicitud } from '../../privado/repositorio';

/**
 * Lee `solicitudes_<tipo>/{id}/documentos/direccion` al abrir la solicitud (spec 027). Devuelve `{ fase, direccion }` con
 * fase = 'cargando' | 'listo' | 'faltante' (el documento no existe: «Falta la dirección») | 'error'.
 * El componente que lo usa se monta una vez por solicitud abierta, así que empieza de cero cada vez.
 */
export const useDireccion = (tipo, id) => {
  const [estado, setEstado] = useState({ fase: 'cargando', direccion: null });
  useEffect(() => {
    let vigente = true;
    leerDireccionDeSolicitud(tipo, id)
      .then((d) => { if (vigente) setEstado(d ? { fase: 'listo', direccion: d } : { fase: 'faltante', direccion: null }); })
      .catch((error) => {
        console.error('Error leyendo la dirección de la solicitud:', error);
        if (vigente) setEstado({ fase: 'error', direccion: null });
      });
    return () => { vigente = false; };
  }, [tipo, id]);
  return estado;
};
