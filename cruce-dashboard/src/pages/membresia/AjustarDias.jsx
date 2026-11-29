import { useMemo, useState } from 'react';
import { CalendarPlus } from 'lucide-react';
import { Button, Field, Modal } from '../../components/ui';
import { validarAjuste } from '../../membresia/validacion';
import { ajustarDias, mensajeDeError } from '../../membresia/repositorio';
import { ajusteManual, estadoDeCuenta, fechaLima } from '../../membresia/vigencia';
import { rolTexto } from './formato';

const clave = (f) => `${f.uid}|${f.rol}`;

/**
 * Ajuste manual de días con motivo (queda en el historial). Se abre con una cuenta elegida (desde Vencen pronto o Vencidas)
 * o sin ella (botón del encabezado), y entonces se busca entre las cuentas con rol. Se monta una vez por apertura.
 */
const AjustarDias = ({ cuentas, inicial, config, ahora, onCancelar, onHecho }) => {
  const [elegida, setElegida] = useState(inicial ? clave(inicial) : '');
  const [filtro, setFiltro] = useState('');
  const [dias, setDias] = useState('');
  const [motivo, setMotivo] = useState('');
  const [errores, setErrores] = useState({});
  const [guardando, setGuardando] = useState(false);
  const [error, setError] = useState('');

  const lista = useMemo(() => {
    const f = filtro.trim().toLowerCase();
    return [...cuentas]
      .filter((c) => !f || `${c.nombre} ${c.negocio}`.toLowerCase().includes(f) || clave(c) === elegida)
      .sort((a, b) => a.nombre.localeCompare(b.nombre, 'es'));
  }, [cuentas, filtro, elegida]);
  const cuenta = cuentas.find((c) => clave(c) === elegida) || null;

  const n = /^-?\d+$/.test(dias.trim()) ? Number(dias.trim()) : null;
  const vista = cuenta && n !== null && n !== 0 && Math.abs(n) <= 365
    ? ajusteManual({ venceX: cuenta.venceX, dias: n, cfg: config, ahora })
    : null;

  const enviar = async (e) => {
    e.preventDefault();
    const r = validarAjuste({ dias, motivo });
    const errs = { ...r.errores };
    if (!cuenta) errs.cuenta = 'Elige la cuenta que quieres ajustar.';
    setErrores(errs);
    if (Object.keys(errs).length) return;
    setGuardando(true);
    setError('');
    try {
      const res = await ajustarDias({ uid: cuenta.uid, rol: cuenta.rol, dias: r.dias, motivo: r.motivo });
      onHecho({ cuenta, dias: r.dias, resultado: res });
    } catch (err) {
      if (err.codigo === 'copias') { onHecho({ cuenta, dias: r.dias, resultado: null, advertencia: err.message }); return; }
      setError(mensajeDeError(err));
      setGuardando(false);
    }
  };

  return (
    <Modal
      title="Ajustar días de membresía"
      size="md"
      onClose={guardando ? () => {} : onCancelar}
      footer={
        <>
          <Button variant="secondary" onClick={onCancelar} disabled={guardando}>Cancelar</Button>
          <Button variant="primary" icon={CalendarPlus} type="submit" form="form-ajuste" loading={guardando}>{guardando ? 'Guardando…' : 'Guardar ajuste'}</Button>
        </>
      }
    >
      <form id="form-ajuste" onSubmit={enviar} noValidate>
        <p className="cell-muted modal-lead">Suma días para regalar o restar para corregir. Queda en el historial con tu motivo.</p>
        {!inicial && (
          <Field label="Buscar cuenta" hint="Escribe parte del nombre o del negocio.">
            <input type="search" value={filtro} onChange={(e) => setFiltro(e.target.value)} />
          </Field>
        )}
        <Field label="Cuenta" error={errores.cuenta}>
          <select value={elegida} onChange={(e) => setElegida(e.target.value)} disabled={!!inicial}>
            <option value="">— Elige una cuenta —</option>
            {lista.map((c) => <option key={clave(c)} value={clave(c)}>{c.nombre} · {rolTexto(c.rol)}</option>)}
          </select>
        </Field>
        <div className="two-cols">
          <Field label="Días a sumar o restar" hint="Ej.: 5 para regalar, −3 para corregir." error={errores.dias}>
            <input type="text" inputMode="numeric" value={dias} onChange={(e) => setDias(e.target.value)} />
          </Field>
          <Field label="Estado actual">
            <input type="text" readOnly value={cuenta ? estadoDeCuenta(cuenta.venceX, config, ahora).texto : '—'} />
          </Field>
        </div>
        {vista && <p className="note" role="status">Después del ajuste: vigente hasta el {fechaLima(vista.venceNuevo)}{vista.venceNuevo === 0 ? ' (sin membresía)' : ''}.</p>}
        <Field label="Motivo" hint="Entre 3 y 200 letras. Ej.: Cortesía por la fiesta del pueblo." error={errores.motivo}>
          <textarea rows="3" maxLength={200} value={motivo} onChange={(e) => setMotivo(e.target.value)} />
        </Field>
        {error && <p className="cell-error" role="alert">{error}</p>}
      </form>
    </Modal>
  );
};

export default AjustarDias;
