import { useCallback, useEffect, useState } from 'react';
import { RefreshCw, UserX } from 'lucide-react';
import toast from 'react-hot-toast';
import { Badge, Button, EmptyState, Modal, PageHeader, Table } from '../components/ui';
import { completarBaja, leerCuentasEnBaja } from '../usuarios/repositorio';
import { antiguedadDe, estadoDeBaja, puedeCompletarBaja } from '../usuarios/baja';
import { mensajeDeEscritura } from '../privado/repositorio';
import { fechaHoraLima } from '../version/codigo';
import { useAhora } from '../membresia/useAhora';

// Cuentas con la baja atascada (spec 028): el vecino pidió eliminar su cuenta y su app no pudo terminar. El administrador la completa
// con UNA transacción (datos privados, reserva del DNI y perfil) que deja su entrada `baja_completada` en el historial (spec 030).
// La cuenta de acceso (Google) no se toca desde aquí: la borra el propio vecino al reintentar o la consola de Firebase.

const Bajas = () => {
  const ahora = useAhora();
  const [lista, setLista] = useState({ estado: 'cargando', cuentas: [] });
  const [destino, setDestino] = useState(null);
  const [confirmado, setConfirmado] = useState(false);
  const [guardando, setGuardando] = useState(false);
  const [error, setError] = useState('');

  const cargar = useCallback(() => {
    leerCuentasEnBaja()
      .then((cuentas) => setLista({ estado: 'listo', cuentas }))
      .catch((e) => { console.error('Error leyendo las cuentas en baja:', e); setLista({ estado: 'error', cuentas: [] }); });
  }, []);
  useEffect(() => { cargar(); }, [cargar]);

  const actualizar = () => { setLista({ estado: 'cargando', cuentas: [] }); cargar(); };
  const abrir = (c) => { setDestino(c); setConfirmado(false); setError(''); };
  const cerrar = () => { if (!guardando) setDestino(null); };

  const completar = async () => {
    setGuardando(true);
    setError('');
    try {
      await completarBaja(destino.id);
      setLista((l) => ({ ...l, cuentas: l.cuentas.filter((c) => c.id !== destino.id) }));
      toast.success(`Baja completada: se borraron el perfil, los datos y el DNI de ${destino.nombre || 'la cuenta'}.`, { duration: 8000 });
      setDestino(null);
    } catch (e) {
      console.error('Error completando la baja:', e);
      setError(mensajeDeEscritura(e));
    } finally {
      setGuardando(false);
    }
  };

  return (
    <div>
      <PageHeader
        title="Cuentas con baja atascada"
        subtitle="Vecinos que pidieron eliminar su cuenta y cuya baja no terminó. Una baja de más de 1 hora se puede completar desde aquí."
        actions={<Button variant="secondary" icon={RefreshCw} onClick={actualizar} loading={lista.estado === 'cargando'}>Actualizar</Button>}
      />
      {lista.estado === 'cargando' && <p className="cell-empty" role="status">Cargando cuentas...</p>}
      {lista.estado === 'error' && <p className="cell-error" role="alert">No se pudieron leer las cuentas. <Button variant="text" onClick={actualizar}>Reintentar</Button></p>}
      {lista.estado === 'listo' && lista.cuentas.length === 0 && <EmptyState icon={UserX} title="No hay bajas pendientes" text="Cuando un vecino pida eliminar su cuenta y no termine, aparecerá aquí." />}
      {lista.estado === 'listo' && lista.cuentas.length > 0 && (
        <Table caption="Cuentas con la baja pendiente">
          <thead><tr><th scope="col">Vecino</th><th scope="col">Pidió la baja</th><th scope="col">Estado</th><th scope="col"><span className="sr-only">Acciones</span></th></tr></thead>
          <tbody>
            {lista.cuentas.map((c) => (
              <tr key={c.id}>
                <td className="cell-strong">{c.nombre || 'Vecino sin nombre'}</td>
                <td>{fechaHoraLima(c.enBaja)} <span className="cell-muted">({antiguedadDe(c.enBaja, ahora)})</span></td>
                <td>{estadoDeBaja(c, ahora) === 'atascada' ? <Badge tone="warning">Atascada</Badge> : <Badge tone="info">En proceso</Badge>}</td>
                <td>
                  <Button variant="danger" onClick={() => abrir(c)} disabled={!puedeCompletarBaja(c, ahora)} aria-label={`Completar baja de ${c.nombre || 'este vecino'}`}>Completar baja</Button>
                  {!puedeCompletarBaja(c, ahora) && <p className="field__hint">Todavía no pasó 1 hora: la app del vecino puede estar terminando.</p>}
                </td>
              </tr>
            ))}
          </tbody>
        </Table>
      )}

      {destino && (
        <Modal
          title={`¿Completar la baja de ${destino.nombre || 'este vecino'}?`}
          size="sm"
          onClose={guardando ? undefined : cerrar}
          footer={(
            <>
              <Button variant="secondary" onClick={cerrar} disabled={guardando}>Cancelar</Button>
              <Button variant="danger" onClick={completar} disabled={!confirmado} loading={guardando}>{guardando ? 'Completando…' : 'Completar baja'}</Button>
            </>
          )}
        >
          <p className="cell-muted modal-lead">
            Se borran <strong>el perfil, los datos privados y la reserva del DNI</strong> de esta cuenta. <strong>No se puede deshacer.</strong> Solo se conserva la constancia de que aceptó el aviso de privacidad (versión y fecha, sin DNI, teléfono, correo ni nombre).{' '}
            La cuenta de acceso (Google) no se borra desde aquí: la borra el propio vecino o la consola de Firebase. Los demás datos del vecino (pedidos, reportes…)
            los borra su app al reintentar la baja. Queda anotado en el Historial de acciones.
          </p>
          <label className="radio-option version-casilla">
            <input type="checkbox" checked={confirmado} onChange={(e) => setConfirmado(e.target.checked)} />
            Confirmo que esta persona pidió eliminar su cuenta
          </label>
          {error && <p className="error-message" role="alert">{error}</p>}
        </Modal>
      )}
    </div>
  );
};

export default Bajas;
