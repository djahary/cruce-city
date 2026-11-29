import { ExternalLink } from 'lucide-react';
import { fechaHoraLima } from '../../version/codigo';
import { urlDeMapa, yaVerificada } from '../../privado/direccion';

/**
 * Dirección de una solicitud (spec 027): texto, referencia, «Abrir en el mapa» (búsqueda por texto, sin coordenadas) y la casilla
 * «Dirección verificada en persona», sin la cual «Aprobar» queda deshabilitado (lo decide quien usa el componente con `motivoSinAprobar`).
 * `estado` = `{ fase, direccion }` de `useDireccion`. Solo la ven el dueño de la solicitud y el administrador (reglas).
 */
const DireccionSolicitud = ({ estado, verificada, onVerificada }) => {
  const { fase, direccion } = estado;
  return (
    <section aria-labelledby="direccion-titulo" className="solicitud-direccion">
      <h3 id="direccion-titulo" className="section-title">Dirección</h3>
      {fase === 'cargando' && <p className="cell-empty" role="status">Cargando la dirección...</p>}
      {fase === 'error' && <p className="cell-error" role="alert">No se pudo leer la dirección de este vecino. No se puede aprobar hasta verla; cierra y vuelve a abrir la solicitud.</p>}
      {fase === 'faltante' && (
        <p className="cell-error" role="alert"><strong>Falta la dirección.</strong> Esta solicitud no la trae: no se puede aprobar hasta que el vecino la complete. Sí puedes rechazarla.</p>
      )}
      {fase === 'listo' && (
        <>
          <dl className="data-grid">
            <div className="data-item full-width"><dt>Dirección</dt><dd className="reporte-texto">{direccion.direccion || '—'}</dd></div>
            <div className="data-item full-width"><dt>Referencia</dt><dd className="reporte-texto">{direccion.referencia || '—'}</dd></div>
          </dl>
          <p>
            <a className="btn btn--secondary" href={urlDeMapa(direccion.direccion)} target="_blank" rel="noopener noreferrer">
              <ExternalLink size={18} aria-hidden="true" /> Abrir en el mapa<span className="sr-only"> (se abre en otra pestaña)</span>
            </a>
          </p>
          <p className="field__hint">Abre un servicio de mapas con el texto de la dirección. No se guarda ninguna ubicación.</p>
          {yaVerificada(direccion) && (
            <p className="cell-muted">Marcada como verificada antes por un administrador el {fechaHoraLima(direccion.verificadaEn)}. Al aprobar se vuelve a sellar.</p>
          )}
          <label className="radio-option version-casilla">
            <input type="checkbox" checked={verificada} onChange={(e) => onVerificada(e.target.checked)} />
            Dirección verificada en persona
          </label>
          <p className="field__hint">Ve a la dirección y comprueba que la información es cierta antes de aprobar. Queda anotado quién la verificó y cuándo.</p>
        </>
      )}
    </section>
  );
};

export default DireccionSolicitud;
