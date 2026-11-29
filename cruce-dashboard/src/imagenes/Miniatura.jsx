import { useEffect, useRef, useState } from 'react';
import { ImageOff } from 'lucide-react';
import { leerImagen } from './repositorio';
import { srcDeImagen, claveDeCache, rutaDeImagen } from './lectura';
import { cacheDeSesion } from './cache';

/**
 * Imagen de un documento leída de `…/imagenes/{imagenId}` (spec 022): `mini` en las listas, `1…3` en el detalle.
 * Perezosa: solo se lee cuando el elemento entra en pantalla, y con la caché de sesión (clave ruta#versión) no repite la lectura.
 * Sin `version` no hay imagen guardada: no lee nada y muestra el hueco. Nunca interpreta HTML (valida con `srcDeImagen`).
 */
const Miniatura = ({ coleccion, id, version, imagenId = 'mini', alt = '', className = 'thumb' }) => {
  const ref = useRef(null);
  const clave = version ? claveDeCache(rutaDeImagen(coleccion, id, imagenId), version) : '';
  const enCache = clave ? srcDeImagen(cacheDeSesion.get(clave)) : null;
  const [estado, setEstado] = useState({ fase: version ? 'espera' : 'sin', src: null });
  const visible = useRef(false);

  useEffect(() => {
    if (!version) return undefined;
    let vigente = true;
    const cargar = () => {
      if (visible.current || !vigente) return;
      visible.current = true;
      leerImagen(coleccion, id, imagenId, version)
        .then((img) => { if (vigente) setEstado(img ? { fase: 'lista', src: srcDeImagen(img) } : { fase: 'error', src: null }); })
        .catch((e) => { console.error('Error leyendo una imagen:', e); if (vigente) setEstado({ fase: 'error', src: null }); });
    };
    visible.current = false;
    if (typeof IntersectionObserver === 'undefined' || !ref.current) { cargar(); return () => { vigente = false; }; }
    const obs = new IntersectionObserver((entradas) => { if (entradas.some((e) => e.isIntersecting)) { cargar(); obs.disconnect(); } });
    obs.observe(ref.current);
    return () => { vigente = false; obs.disconnect(); };
  }, [coleccion, id, imagenId, version]);

  const src = enCache || estado.src;
  if (!version) return <span ref={ref} className={`${className} thumb--empty`} role="img" aria-label="Sin foto"><ImageOff size={18} aria-hidden="true" /></span>;
  if (src) return <img ref={ref} src={src} alt={alt} className={className} />;
  return (
    <span ref={ref} className={`${className} thumb--empty`} role="img" aria-label={estado.fase === 'error' ? 'No se pudo cargar la foto' : 'Cargando la foto'}>
      <ImageOff size={18} aria-hidden="true" />
    </span>
  );
};

export default Miniatura;
