import { useState } from 'react';
import { Check, X, RefreshCw } from 'lucide-react';
import { Button, Field, Modal } from '../../components/ui';
import { validarMotivo } from '../../membresia/validacion';
import { aplicarPago, aprobarPago, mensajeDeError, rechazarPago } from '../../membresia/repositorio';
import { fechaLima, reciboTexto } from '../../membresia/vigencia';
import { rolTexto, soles } from './formato';

/** Resumen del pago que se repite en los diálogos de confirmación: nombra al vecino. */
const ResumenPago = ({ pago, periodo }) => (
  <dl className="data-grid">
    <div className="data-item"><dt>Vecino</dt><dd>{pago.nombre || 'Vecino sin nombre'}</dd></div>
    <div className="data-item"><dt>Rol</dt><dd>{rolTexto(pago.rol)}</dd></div>
    <div className="data-item"><dt>Monto</dt><dd>{soles(pago.monto)}</dd></div>
    <div className="data-item"><dt>N.º de operación</dt><dd>{pago.operacion}</dd></div>
    {periodo !== undefined && (
      <div className="data-item full-width">
        <dt>Quedará cubierto</dt>
        <dd>{periodo ? `del ${fechaLima(periodo.desde)} al ${fechaLima(periodo.hasta)}` : 'El periodo se calcula al confirmar.'}</dd>
      </div>
    )}
  </dl>
);

/** Aprobar: confirma, hace la transacción (paso 1) y aplica el vencimiento (paso 2). Se monta una vez por pago. */
export const ConfirmarAprobacion = ({ pago, periodo, onCancelar, onHecho }) => {
  const [guardando, setGuardando] = useState(false);
  const [error, setError] = useState('');

  const confirmar = async () => {
    setGuardando(true);
    setError('');
    let paso1;
    try {
      paso1 = await aprobarPago(pago.id);
    } catch (e) {
      setError(mensajeDeError(e));
      setGuardando(false);
      return;
    }
    try {
      const aplicado = await aplicarPago({ uid: paso1.uid, rol: paso1.rol, periodoHasta: paso1.hasta, numero: paso1.numero });
      onHecho({ ok: true, pago, paso1, aplicado });
    } catch (e) {
      onHecho({ ok: false, pago, paso1, error: mensajeDeError(e) });
    }
  };

  return (
    <Modal
      title={`¿Aprobar el pago de ${pago.nombre || 'este vecino'}?`}
      size="sm"
      onClose={guardando ? () => {} : onCancelar}
      footer={
        <>
          <Button variant="secondary" onClick={onCancelar} disabled={guardando}>Cancelar</Button>
          <Button variant="success" icon={Check} loading={guardando} onClick={confirmar}>{guardando ? 'Aprobando…' : 'Aprobar pago'}</Button>
        </>
      }
    >
      <p className="cell-muted modal-lead">Se genera el recibo y se habilita su membresía de inmediato. Comprueba antes que el número de operación coincide con tu Yape.</p>
      <ResumenPago pago={pago} periodo={periodo} />
      {error && <p className="cell-error" role="alert">{error}</p>}
    </Modal>
  );
};

/** El pago ya figura Aprobado pero el paso 2 se cortó: dice qué falta y deja reaplicar en el momento. */
export const ResultadoAprobacion = ({ resultado, onCerrar, onHecho }) => {
  const [guardando, setGuardando] = useState(false);
  const [error, setError] = useState(resultado.error);
  const { pago, paso1 } = resultado;

  const reaplicar = async () => {
    setGuardando(true);
    setError('');
    try {
      const aplicado = await aplicarPago({ uid: paso1.uid, rol: paso1.rol, periodoHasta: paso1.hasta, numero: paso1.numero });
      onHecho({ ok: true, pago, paso1, aplicado });
    } catch (e) {
      setError(mensajeDeError(e));
      setGuardando(false);
    }
  };

  return (
    <Modal
      title="El pago quedó aprobado, pero falta terminar"
      size="sm"
      onClose={guardando ? () => {} : onCerrar}
      footer={
        <>
          <Button variant="secondary" onClick={onCerrar} disabled={guardando}>Cerrar</Button>
          <Button variant="primary" icon={RefreshCw} loading={guardando} onClick={reaplicar}>{guardando ? 'Reaplicando…' : 'Reaplicar'}</Button>
        </>
      }
    >
      <p className="cell-muted modal-lead">
        Se generó el recibo {reciboTexto(paso1.numero)} para {pago.nombre || 'este vecino'}, pero no se pudo actualizar todo su vencimiento.
        Pulsa <strong>Reaplicar</strong> para terminar; no suma días otra vez. También puedes hacerlo luego desde Historial.
      </p>
      {error && <p className="cell-error" role="alert">{error}</p>}
    </Modal>
  );
};

/** Rechazar: pide el motivo (3 a 200 letras), lo guarda y avisa al vecino. */
export const FormularioRechazo = ({ pago, onCancelar, onHecho }) => {
  const [motivo, setMotivo] = useState('');
  const [errorMotivo, setErrorMotivo] = useState('');
  const [guardando, setGuardando] = useState(false);
  const [error, setError] = useState('');

  const enviar = async (e) => {
    e.preventDefault();
    const r = validarMotivo(motivo);
    if (!r.ok) { setErrorMotivo(r.error); return; }
    setErrorMotivo('');
    setGuardando(true);
    setError('');
    try {
      const { avisado } = await rechazarPago(pago.id, r.valor);
      onHecho({ pago, avisado });
    } catch (err) {
      setError(mensajeDeError(err));
      setGuardando(false);
    }
  };

  return (
    <Modal
      title={`¿Rechazar el pago de ${pago.nombre || 'este vecino'}?`}
      size="sm"
      onClose={guardando ? () => {} : onCancelar}
      footer={
        <>
          <Button variant="secondary" onClick={onCancelar} disabled={guardando}>Cancelar</Button>
          <Button variant="danger" icon={X} type="submit" form="form-rechazo" loading={guardando}>{guardando ? 'Rechazando…' : 'Rechazar pago'}</Button>
        </>
      }
    >
      <form id="form-rechazo" onSubmit={enviar} noValidate>
        <p className="cell-muted modal-lead">El vecino verá el motivo y podrá enviar otra captura.</p>
        <ResumenPago pago={pago} />
        <Field label="Motivo del rechazo" hint="Entre 3 y 200 letras. Ej.: La captura no se lee." error={errorMotivo}>
          <textarea rows="3" maxLength={200} value={motivo} onChange={(e) => setMotivo(e.target.value)} autoFocus />
        </Field>
        {error && <p className="cell-error" role="alert">{error}</p>}
      </form>
    </Modal>
  );
};
