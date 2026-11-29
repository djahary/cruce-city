import { useState } from 'react';
import { Phone } from 'lucide-react';
import { Button, Field, Modal } from '../../components/ui';
import { LEYENDA_TELEFONO, validarTelefonoDeclarado } from '../../privado/cuenta';
import { corregirTelefonoDeVecino, mensajeDeEscritura } from '../../privado/repositorio';

/**
 * «Corregir teléfono» (spec 026): escribe SOLO `telefono` en `users/{uid}/privado/datos`. Es un dato declarado por el vecino, no verificado:
 * se corrige solo después de confirmarlo con él. Se monta una vez por vecino.
 */
const CorregirTelefono = ({ vecino, onCancelar, onHecho }) => {
  const [valor, setValor] = useState(vecino.telefono || '');
  const [error, setError] = useState('');
  const [guardando, setGuardando] = useState(false);

  const guardar = async (e) => {
    e.preventDefault();
    const r = validarTelefonoDeclarado(valor);
    if (!r.ok) { setError(r.error); return; }
    if (r.valor === vecino.telefono) { setError('Es el mismo número que ya tiene guardado.'); return; }
    setGuardando(true);
    setError('');
    try {
      await corregirTelefonoDeVecino(vecino.id, r.valor);
      onHecho(r.valor);
    } catch (err) {
      console.error('Error corrigiendo el teléfono:', err);
      setError(mensajeDeEscritura(err));
      setGuardando(false);
    }
  };

  return (
    <Modal
      title={`Corregir el teléfono de ${vecino.nombre || 'este vecino'}`}
      size="sm"
      onClose={guardando ? undefined : onCancelar}
      footer={(
        <>
          <Button variant="secondary" onClick={onCancelar} disabled={guardando}>Cancelar</Button>
          <Button type="submit" form="form-corregir-telefono" icon={Phone} loading={guardando}>{guardando ? 'Guardando…' : 'Guardar teléfono'}</Button>
        </>
      )}
    >
      <form id="form-corregir-telefono" onSubmit={guardar} noValidate>
        <p className="cell-muted modal-lead">El teléfono es un dato <strong>{LEYENDA_TELEFONO}</strong>: lo escribió el vecino al registrarse. Corrígelo solo después de confirmarlo con él.</p>
        <Field label="Teléfono (9 números, empieza con 9)" error={error || undefined} hint="Por ejemplo 987654321. Los espacios y guiones se quitan solos.">
          <input type="text" inputMode="numeric" autoComplete="off" value={valor} onChange={(e) => { setValor(e.target.value); setError(''); }} />
        </Field>
      </form>
    </Modal>
  );
};

export default CorregirTelefono;
