import { useEffect, useState } from 'react';
import { Check, Maximize2, Minimize2, X } from 'lucide-react';
import { Button, Modal } from '../../components/ui';
import { aSrc } from '../../membresia/imagen';
import { contarAprobadosConCodigo, leerPerfilDePago } from '../../membresia/repositorio';
import { DIA_MS, fechaHoraLima, fechaLima, periodoDePago, estadoDeCuenta } from '../../membresia/vigencia';
import { rolTexto, soles } from './formato';

const precioDe = (cfg, rol) => (cfg ? (rol === 'tienda' ? cfg.precioTienda : cfg.precioTaxi) : null);

/**
 * Constancia de un pago: datos para compararlos con tu Yape (la operación va en grande), vencimiento actual, periodo que se
 * otorgaría y la captura ampliable. Desde aquí se pasa a Aprobar o Rechazar (cada uno con su confirmación).
 * Se monta una vez por pago abierto, así que el estado de carga empieza de cero cada vez.
 */
const ModalConstancia = ({ pago, config, ahora, onCerrar, onAprobar, onRechazar }) => {
  const [info, setInfo] = useState({ estado: 'cargando' });
  const [real, setReal] = useState(false);
  const [sinImagen, setSinImagen] = useState(false);

  useEffect(() => {
    let vigente = true;
    Promise.all([leerPerfilDePago(pago.uid, pago.rol), contarAprobadosConCodigo(pago.codigo)])
      .then(([perfil, repetidos]) => { if (vigente) setInfo({ estado: 'listo', perfil, repetidos }); })
      .catch((error) => { console.error('Error leyendo el perfil del pago:', error); if (vigente) setInfo({ estado: 'error' }); });
    return () => { vigente = false; };
  }, [pago.uid, pago.rol, pago.codigo]);

  const perfil = info.estado === 'listo' ? info.perfil : null;
  const periodo = perfil && config ? periodoDePago({ venceX: perfil.venceX, cfg: config, ahora }) : null;
  const estadoActual = perfil && config ? estadoDeCuenta(perfil.venceX, config, ahora) : null;
  const precio = precioDe(config, pago.rol);

  const avisos = [];
  if (!config) avisos.push('La membresía todavía no está configurada: no se puede calcular el periodo.');
  if (config && precio !== null && Math.abs(precio - pago.monto) > 0.001) avisos.push(`El monto pagado (${soles(pago.monto)}) es distinto al precio actual (${soles(precio)}).`);
  if (perfil && !perfil.existe) avisos.push('Esta cuenta ya no existe.');
  else if (perfil && !perfil.tieneRol) avisos.push(`Este vecino ya no tiene el rol de ${rolTexto(pago.rol).toLowerCase()}.`);
  if (info.estado === 'listo' && info.repetidos > 0) avisos.push(`Ya hay ${info.repetidos} pago(s) aprobado(s) con este mismo código.`);
  if (pago.creadoEn && ahora - pago.creadoEn > 7 * DIA_MS) avisos.push('Este pago lleva más de 7 días esperando.');
  if (info.estado === 'error') avisos.push('No se pudo leer el perfil de este vecino. Revisa tu conexión antes de aprobar.');

  return (
    <Modal
      title="Constancia de pago"
      size="lg"
      onClose={onCerrar}
      footer={
        <>
          <Button variant="secondary" onClick={onCerrar}>Cerrar</Button>
          <Button variant="danger" icon={X} onClick={() => onRechazar(pago)}>Rechazar</Button>
          {/* Sin configuración no se puede calcular el periodo; sin cuenta no hay a quién habilitar. */}
          <Button variant="success" icon={Check} onClick={() => onAprobar(pago, periodo)} disabled={!config || info.estado === 'cargando' || (perfil && !perfil.existe)}>Aprobar</Button>
        </>
      }
    >
      <dl className="data-grid">
        <div className="data-item"><dt>Vecino</dt><dd>{pago.nombre || 'Vecino sin nombre'}</dd></div>
        <div className="data-item"><dt>Rol</dt><dd>{rolTexto(pago.rol)}</dd></div>
        <div className="data-item"><dt>Código</dt><dd>{pago.codigo}</dd></div>
        <div className="data-item"><dt>Monto</dt><dd>{soles(pago.monto)}</dd></div>
        <div className="data-item"><dt>N.º de operación (compáralo con tu Yape)</dt><dd className="constancia__op">{pago.operacion}</dd></div>
        <div className="data-item"><dt>Enviado</dt><dd>{fechaHoraLima(pago.creadoEn)}</dd></div>
        <div className="data-item">
          <dt>Estado de su membresía</dt>
          <dd>{info.estado === 'cargando' ? 'Cargando…' : estadoActual ? estadoActual.texto : '—'}</dd>
        </div>
        <div className="data-item">
          <dt>Si lo apruebas, queda cubierto</dt>
          <dd>{periodo ? `del ${fechaLima(periodo.desde)} al ${fechaLima(periodo.hasta)}` : info.estado === 'cargando' ? 'Cargando…' : '—'}</dd>
        </div>
      </dl>

      {avisos.length > 0 && (
        <ul className="note constancia__avisos" role="status">
          {avisos.map((a) => <li key={a}>{a}</li>)}
        </ul>
      )}

      <div className="constancia__barra">
        <h3 className="section-title">Captura del pago</h3>
        {!sinImagen && pago.captura && (
          <Button variant="secondary" icon={real ? Minimize2 : Maximize2} onClick={() => setReal(!real)} aria-pressed={real}>
            {real ? 'Reducir' : 'Ampliar'}
          </Button>
        )}
      </div>
      <div className="constancia__marco" role="region" aria-label="Captura del pago, desplázala si es más grande que la ventana" tabIndex={0}>
        {pago.captura && !sinImagen ? (
          <img
            className={`constancia__img${real ? ' constancia__img--real' : ''}`}
            src={aSrc(pago.captura)}
            alt={`Captura del pago de ${pago.nombre || 'este vecino'}, operación ${pago.operacion}`}
            onError={() => setSinImagen(true)}
          />
        ) : (
          <p className="cell-empty">{pago.captura ? 'La captura no se pudo mostrar.' : 'Este pago no trae captura.'}</p>
        )}
      </div>
    </Modal>
  );
};

export default ModalConstancia;
