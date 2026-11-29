import { useEffect, useState } from 'react';
import { KeyRound } from 'lucide-react';
import { Button, Modal } from '../../components/ui';
import { leerReservaDeDni, liberarDniReservado, mensajeDeEscritura } from '../../privado/repositorio';

/**
 * «Liberar DNI» (spec 026): el administrador borra `dnis/{dni}` (la reserva de «un DNI, una cuenta») después de comprobar a la persona.
 * La cuenta y los datos del vecino NO se tocan; para corregir un DNI mal escrito el vecino lo vuelve a poner desde la app.
 * Antes de borrar se lee la reserva (1 lectura, solo del administrador) para decir de quién es. Se monta una vez por vecino.
 */
const LiberarDni = ({ vecino, nombreDe, onCancelar, onHecho }) => {
  const [reserva, setReserva] = useState({ fase: 'comprobando' });
  const [comprobado, setComprobado] = useState(false);
  const [guardando, setGuardando] = useState(false);
  const [error, setError] = useState('');

  useEffect(() => {
    let vigente = true;
    leerReservaDeDni(vecino.dni)
      .then((r) => { if (vigente) setReserva({ fase: r.reservado ? 'reservado' : 'libre', uid: r.uid }); })
      .catch((e) => { console.error('Error leyendo la reserva del DNI:', e); if (vigente) setReserva({ fase: 'error', mensaje: mensajeDeEscritura(e) }); });
    return () => { vigente = false; };
  }, [vecino.dni]);

  const liberar = async () => {
    setGuardando(true);
    setError('');
    try {
      await liberarDniReservado(vecino.dni, reserva.uid || vecino.id);
      onHecho();
    } catch (e) {
      console.error('Error liberando el DNI:', e);
      setError(mensajeDeEscritura(e));
      setGuardando(false);
    }
  };

  const deOtra = reserva.fase === 'reservado' && reserva.uid && reserva.uid !== vecino.id;
  const puede = reserva.fase === 'reservado' && comprobado;

  return (
    <Modal
      title={`Liberar el DNI de ${vecino.nombre || 'este vecino'}`}
      size="sm"
      onClose={guardando ? undefined : onCancelar}
      footer={(
        <>
          <Button variant="secondary" onClick={onCancelar} disabled={guardando}>Cancelar</Button>
          <Button variant="danger" icon={KeyRound} onClick={liberar} disabled={!puede} loading={guardando}>{guardando ? 'Liberando…' : 'Liberar DNI'}</Button>
        </>
      )}
    >
      <p className="cell-muted modal-lead">
        Se borra la reserva del DNI <strong>{vecino.dni}</strong>: así una cuenta puede volver a usarlo. <strong>La cuenta y los datos del vecino no se borran.</strong>
        Para corregir un DNI mal escrito, el vecino lo vuelve a poner desde la app. Úsalo solo después de comprobar en persona a quién pertenece el DNI.
      </p>
      {reserva.fase === 'comprobando' && <p className="cell-empty" role="status">Comprobando la reserva del DNI...</p>}
      {reserva.fase === 'error' && <p className="cell-error" role="alert">No se pudo comprobar la reserva. {reserva.mensaje}</p>}
      {reserva.fase === 'libre' && <p className="note" role="status">Este DNI ya está libre: no hay nada que liberar.</p>}
      {reserva.fase === 'reservado' && (
        <p className="note" role="status">
          El DNI está reservado {deOtra ? <>por <strong>otra cuenta</strong>{nombreDe(reserva.uid) ? <> ({nombreDe(reserva.uid)})</> : null}</> : <>por la cuenta de <strong>{vecino.nombre || 'este vecino'}</strong></>}.
        </p>
      )}
      {reserva.fase === 'reservado' && (
        <label className="radio-option version-casilla">
          <input type="checkbox" checked={comprobado} onChange={(e) => setComprobado(e.target.checked)} />
          Ya comprobé en persona a quién pertenece este DNI
        </label>
      )}
      {error && <p className="error-message" role="alert">{error}</p>}
    </Modal>
  );
};

export default LiberarDni;
