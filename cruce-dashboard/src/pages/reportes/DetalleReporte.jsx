import { useState } from 'react';
import { Phone } from 'lucide-react';
import { Badge, Button, Modal } from '../../components/ui';
import { fechaHoraLima } from '../../version/codigo';
import { etiquetaDeCategoria } from '../../reportes/categorias';
import { etiquetaDeEstado, tonoDeEstado } from '../../reportes/estados';
import { androidCompleto } from '../../reportes/android';
import { leerContacto, mensajeDeError } from '../../reportes/repositorio';
import Captura from './Captura';

/** Teléfono del vecino: se lee SOLO al pulsar el botón y se descarta al cerrar el detalle. Nunca se guarda en el reporte ni va a la consola. */
const Contacto = ({ uid }) => {
  const [c, setC] = useState({ fase: 'oculto' });
  const ver = () => {
    setC({ fase: 'cargando' });
    leerContacto(uid)
      .then((datos) => setC(datos && datos.telefono ? { fase: 'listo', telefono: datos.telefono } : { fase: 'sin' }))
      .catch((error) => { console.error('Error leyendo el contacto:', error); setC({ fase: 'error', mensaje: mensajeDeError(error) }); });
  };
  if (c.fase === 'listo') {
    return <p><a className="reporte-telefono" href={`tel:${c.telefono.replace(/[^\d+]/g, '')}`}>{c.telefono}</a> <span className="cell-muted">Contáctalo por los medios de la directiva.</span></p>;
  }
  return (
    <div>
      <Button variant="secondary" icon={Phone} onClick={ver} loading={c.fase === 'cargando'}>Ver teléfono de contacto</Button>
      {c.fase === 'sin' && <p className="cell-muted" role="status">Este vecino no tiene teléfono guardado.</p>}
      {c.fase === 'error' && <p className="cell-error" role="alert">No se pudo leer el contacto. {c.mensaje}</p>}
    </div>
  );
};

/**
 * Detalle de un reporte (ventana grande): quién reporta, qué pasó, datos técnicos, captura y contacto bajo demanda.
 * `pie` = botones de acción; `aviso` = nota discreta (p. ej. que no se pudo marcar como visto); `contenidoExtra` = confirmaciones.
 */
const DetalleReporte = ({ reporte, onCerrar, pie, aviso, contenidoExtra }) => (
  <Modal title={`Reporte de ${reporte.nombre || 'un vecino'}`} size="lg" onClose={onCerrar} footer={pie}>
    <dl className="data-grid">
      <div className="data-item"><dt>Vecino</dt><dd>{reporte.nombre || '—'}</dd></div>
      <div className="data-item"><dt>Categoría</dt><dd>{etiquetaDeCategoria(reporte.categoria)}</dd></div>
      <div className="data-item"><dt>Enviado</dt><dd>{fechaHoraLima(reporte.creadoEn)} (hora de Lima)</dd></div>
      <div className="data-item"><dt>Estado</dt><dd><Badge tone={tonoDeEstado(reporte.estado)}>{etiquetaDeEstado(reporte.estado)}</Badge></dd></div>
      {reporte.actualizadoEn > 0 && reporte.estado !== 'nuevo' && (
        <div className="data-item"><dt>Último cambio</dt><dd>{etiquetaDeEstado(reporte.estado)} el {fechaHoraLima(reporte.actualizadoEn)}</dd></div>
      )}
    </dl>

    <h3 className="reporte-seccion">Qué pasó</h3>
    <p className="reporte-texto">{reporte.descripcion}</p>

    <h3 className="reporte-seccion">Datos técnicos</h3>
    <dl className="data-grid">
      <div className="data-item"><dt>Versión de la app</dt><dd>{reporte.appVersionName || '—'} (código {reporte.appVersionCode || '—'})</dd></div>
      <div className="data-item"><dt>Android</dt><dd>{androidCompleto(reporte.androidSdk)}</dd></div>
      <div className="data-item"><dt>Modelo</dt><dd>{reporte.modelo || '—'}</dd></div>
    </dl>

    <h3 className="reporte-seccion">Captura</h3>
    <Captura reporte={reporte} />

    <h3 className="reporte-seccion">Cómo contactarlo</h3>
    <Contacto uid={reporte.uid} />

    {aviso && <p className="note reporte-aviso" role="status">{aviso}</p>}
    {contenidoExtra}
  </Modal>
);

export default DetalleReporte;

