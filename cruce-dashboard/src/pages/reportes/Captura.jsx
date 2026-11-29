import { useCallback, useEffect, useState } from 'react';
import { Button } from '../../components/ui';
import { leerCaptura, mensajeDeError } from '../../reportes/repositorio';
import { capturaComoImagen } from '../../reportes/lectura';

/**
 * Captura de pantalla del reporte. Se lee SOLO al montarse (al abrir el detalle) y solo si el reporte dice que tiene una; el listado nunca
 * la baja. En un reporte resuelto no se lee: la captura se borra al resolver (decisión 0018 §3). Se muestra como imagen validada
 * (`capturaComoImagen`), nunca como HTML. Se amplía y se reduce con el mismo botón.
 */
const Captura = ({ reporte }) => {
  const resuelto = reporte.estado === 'resuelto';
  const [estado, setEstado] = useState(resuelto ? { fase: 'borrada' } : { fase: 'cargando' });
  const [ampliada, setAmpliada] = useState(false);

  const cargar = useCallback(() => {
    leerCaptura(reporte.id)
      .then((valor) => {
        if (valor === null) { setEstado({ fase: 'faltante' }); return; }
        const src = capturaComoImagen(valor);
        setEstado(src ? { fase: 'lista', src } : { fase: 'invalida' });
      })
      .catch((error) => { console.error('Error leyendo la captura:', error); setEstado({ fase: 'error', mensaje: mensajeDeError(error) }); });
  }, [reporte.id]);

  useEffect(() => { if (!resuelto) cargar(); }, [resuelto, cargar]);

  if (!reporte.tieneCaptura) return <p className="cell-muted">El vecino no adjuntó una captura.</p>;
  if (resuelto || estado.fase === 'borrada') return <p className="cell-muted">La captura se borró al resolver el reporte.</p>;
  if (estado.fase === 'cargando') return <p className="cell-empty" role="status">Cargando captura...</p>;
  if (estado.fase === 'faltante') return <p className="cell-muted">La captura ya no está guardada.</p>;
  if (estado.fase === 'invalida') return <p className="cell-error" role="alert">La captura no es una imagen válida.</p>;
  if (estado.fase === 'error') {
    return <p className="cell-error" role="alert">No se pudo cargar la captura. {estado.mensaje} <Button variant="text" onClick={() => { setEstado({ fase: 'cargando' }); cargar(); }}>Reintentar</Button></p>;
  }
  return (
    <button type="button" className={`reporte-captura${ampliada ? ' reporte-captura--ampliada' : ''}`} onClick={() => setAmpliada((v) => !v)} aria-label={ampliada ? 'Reducir la captura' : 'Ampliar la captura'}>
      <img src={estado.src} alt="Captura de pantalla que envió el vecino" />
    </button>
  );
};

export default Captura;
