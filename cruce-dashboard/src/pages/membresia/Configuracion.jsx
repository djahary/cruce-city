import { useState } from 'react';
import { ImageUp, RefreshCw, Save, Search, Trash2 } from 'lucide-react';
import toast from 'react-hot-toast';
import { Button, Card, Field, Modal } from '../../components/ui';
import { comprimirHastaTope, aSrc } from '../../membresia/imagen';
import { guardarConfiguracion, mensajeDeError, planSincronizacion, sincronizarMembresias } from '../../membresia/repositorio';
import { LIMITES, TOPE_IMAGEN, validarConfig } from '../../membresia/validacion';
import { DIA_MS, aFechaInputLima, clasificarCuentas, fechaLima } from '../../membresia/vigencia';

const texto = (n) => (n === undefined || n === null ? '' : String(n));

/** Valores del formulario (todo en texto, como salen de los campos). Sin configuración guardada: cobro APAGADO y los valores del contrato. */
const inicial = (config, cobro, ahora) => ({
  habilitada: config ? config.habilitada : false,
  cobroDesde: config && config.cobroDesde ? aFechaInputLima(config.cobroDesde) : aFechaInputLima(ahora + 30 * DIA_MS),
  precioTienda: config ? texto(config.precioTienda) : '',
  precioTaxi: config ? texto(config.precioTaxi) : '',
  duracionDias: config ? texto(config.duracionDias) : '30',
  graciaDias: config ? texto(config.graciaDias) : '0',
  diasGratisNuevas: config ? texto(config.diasGratisNuevas) : '7',
  beneficiario: cobro ? cobro.beneficiario : '',
  instrucciones: cobro ? cobro.instrucciones : '',
  qrYape: cobro ? cobro.qrYape : '',
});

/** ¿Cambia algo que afecta a quién queda suspendido o cuánto se cobra? Entonces se pide confirmación al encender el cobro. */
const afectaAlCobro = (a, b) => ['habilitada', 'cobroDesde', 'precioTienda', 'precioTaxi', 'duracionDias', 'graciaDias'].some((k) => a[k] !== b[k]);

/** Diálogo de confirmación con consecuencias: cuántas cuentas quedarían vencidas con la configuración nueva. */
const ConfirmarCobro = ({ config, vencerian, ahora, guardando, error, onCancelar, onConfirmar }) => {
  const yaCorre = config.cobroDesde <= ahora;
  return (
    <Modal
      title="Vas a encender el cobro"
      size="sm"
      onClose={guardando ? () => {} : onCancelar}
      footer={
        <>
          <Button variant="secondary" onClick={onCancelar} disabled={guardando}>Cancelar</Button>
          <Button variant="primary" icon={Save} loading={guardando} onClick={onConfirmar}>{guardando ? 'Guardando…' : 'Guardar y encender'}</Button>
        </>
      }
    >
      <p className="cell-muted modal-lead">
        {yaCorre
          ? 'La fecha de inicio ya pasó: desde este momento los vendedores y choferes sin pago vigente dejarán de verse en la app.'
          : `Desde el ${fechaLima(config.cobroDesde)}, los vendedores y choferes sin pago vigente dejarán de verse en la app.`}
      </p>
      <p>{vencerian === 0 ? 'Ninguna cuenta quedaría vencida con esta configuración.' : `${vencerian} cuenta(s) quedarían vencidas con esta configuración.`}</p>
      <p className="cell-muted">No se borra nada: pueden renovar cuando quieran.</p>
      {error && <p className="cell-error" role="alert">{error}</p>}
    </Modal>
  );
};

/** Sincronizar membresías: revisa y repara los vencimientos copiados en productos, anuncios, banners y choferes. */
const Sincronizar = () => {
  const [plan, setPlan] = useState(null); // { estado: 'revisando' | 'listo' | 'error', datos }
  const [confirmando, setConfirmando] = useState(false);
  const [avance, setAvance] = useState(null);
  const [error, setError] = useState('');

  const revisar = async () => {
    setPlan({ estado: 'revisando' });
    setError('');
    try { setPlan({ estado: 'listo', datos: await planSincronizacion() }); } catch (e) { console.error(e); setPlan({ estado: 'error' }); }
  };

  const aplicar = async () => {
    setAvance({ hechas: 0, total: plan.datos.escrituras.length });
    setError('');
    try {
      const r = await sincronizarMembresias((hechas, total) => setAvance({ hechas, total }));
      setConfirmando(false);
      setAvance(null);
      setPlan(null);
      toast.success(`Sincronizado: ${r.productos} producto(s), ${r.anuncios} anuncio(s) y ${r.banners} banner(s).${r.choferesQuitados ? ` ${r.choferesQuitados} chofer(es) vencido(s) se quitaron de los activos.` : ''}${r.choferesPendientes ? ` ${r.choferesPendientes} chofer(es) se corrigen solos cuando su app envíe su posición.` : r.choferes ? ` ${r.choferes} chofer(es).` : ''}`, { duration: 8000 });
    } catch (e) {
      setAvance(null);
      setError(mensajeDeError(e));
    }
  };

  const d = plan?.datos;
  const total = d ? d.productos + d.anuncios + d.banners + d.choferesQuitar : 0;
  return (
    <Card title="Sincronizar membresías">
      <p className="cell-muted modal-lead">
        Cada producto, anuncio y banner copia el vencimiento de su tienda (y cada chofer activo el de su taxi). Si algo quedó desfasado o
        sin fecha, <strong>desaparece de la app</strong> cuando el cobro está encendido. Primero se revisa, sin cambiar nada.
      </p>
      <div className="toolbar toolbar--start">
        <Button variant="secondary" icon={Search} onClick={revisar} loading={plan?.estado === 'revisando'}>{plan?.estado === 'revisando' ? 'Revisando…' : 'Revisar'}</Button>
      </div>
      {plan?.estado === 'error' && <p className="cell-error" role="alert">No se pudo revisar. Vuelve a intentar.</p>}
      {d && (
        <div role="status">
          {total === 0 && d.choferes === 0 ? (
            <p>Todo está al día: no hay nada que sincronizar.</p>
          ) : (
            <>
              <p>
                Por corregir: <strong>{d.productos}</strong> producto(s), <strong>{d.anuncios}</strong> anuncio(s), <strong>{d.banners}</strong> banner(s)
                {d.choferesQuitar > 0 && <>, <strong>{d.choferesQuitar}</strong> chofer(es) vencido(s) que se quitarán de los activos</>}
                {d.choferes > 0 && <> y <strong>{d.choferes}</strong> chofer(es) activo(s) (estos se corrigen solos cuando su app envíe su posición)</>}.
              </p>
              {total > 0 && <Button variant="primary" icon={RefreshCw} onClick={() => setConfirmando(true)}>Sincronizar ahora</Button>}
            </>
          )}
        </div>
      )}
      {confirmando && (
        <Modal
          title="¿Sincronizar las membresías?"
          size="sm"
          onClose={avance ? () => {} : () => setConfirmando(false)}
          footer={
            <>
              <Button variant="secondary" onClick={() => setConfirmando(false)} disabled={!!avance}>Cancelar</Button>
              <Button variant="primary" icon={RefreshCw} loading={!!avance} onClick={aplicar}>{avance ? `Escribiendo ${avance.hechas} de ${avance.total}…` : 'Sincronizar'}</Button>
            </>
          }
        >
          <p className="cell-muted modal-lead">Se van a actualizar {total} documento(s). Se pueden repetir las veces que haga falta; no suma días a nadie.</p>
          <p className="cell-muted">Lee todos los productos con sus imágenes, así que puede tardar y gasta datos: úsalo solo cuando haga falta.</p>
          {error && <p className="cell-error" role="alert">{error}</p>}
        </Modal>
      )}
    </Card>
  );
};

/**
 * Configuración de la membresía: interruptor, fecha de inicio, precios, duración, gracia, días gratis de cuentas nuevas y datos de pago
 * (QR de Yape, beneficiario e instrucciones; sin números de teléfono). Se monta con los datos ya leídos y arranca de ellos.
 */
const Configuracion = ({ config, cobro, cuentas, ahora, onGuardado }) => {
  const [form, setForm] = useState(() => inicial(config, cobro, ahora));
  const [guardado] = useState(() => inicial(config, cobro, ahora));
  const [errores, setErrores] = useState({});
  const [guardando, setGuardando] = useState(false);
  const [errorGuardar, setErrorGuardar] = useState('');
  const [qrEstado, setQrEstado] = useState({ cargando: false, error: '' });
  const [confirmar, setConfirmar] = useState(null); // resultado de validarConfig pendiente de confirmar

  const cambiar = (campo) => (e) => setForm((f) => ({ ...f, [campo]: e.target.value }));

  const elegirQr = async (e) => {
    const archivo = e.target.files?.[0];
    e.target.value = '';
    if (!archivo) return;
    setQrEstado({ cargando: true, error: '' });
    try {
      const r = await comprimirHastaTope(archivo, TOPE_IMAGEN);
      setForm((f) => ({ ...f, qrYape: r.base64 }));
      setErrores((x) => ({ ...x, qrYape: undefined }));
      setQrEstado({ cargando: false, error: '' });
    } catch (err) {
      setQrEstado({ cargando: false, error: err.message });
    }
  };

  const guardar = async (r) => {
    setGuardando(true);
    setErrorGuardar('');
    try {
      await guardarConfiguracion(r);
      setConfirmar(null);
      toast.success('Configuración guardada.');
      onGuardado();
    } catch (err) {
      setErrorGuardar(mensajeDeError(err));
      setGuardando(false);
    }
  };

  const enviar = (e) => {
    e.preventDefault();
    const r = validarConfig(form);
    setErrores(r.errores);
    if (!r.ok) {
      const primero = document.querySelector('.config-form [aria-invalid="true"]');
      primero?.focus();
      return;
    }
    if (r.config.habilitada && afectaAlCobro(form, guardado)) { setConfirmar(r); return; }
    guardar(r);
  };

  const vencerian = confirmar ? clasificarCuentas(cuentas, { ...confirmar.config }, ahora).vencidas.length : 0;
  const peso = Math.round(form.qrYape.length / 1000);

  return (
    <div>
      {!config && <p className="note" role="status">Todavía no configuraste la membresía: nadie será suspendido. Completa los datos y guárdalos; el cobro empieza apagado.</p>}
      <form className="config-form" onSubmit={enviar} noValidate>
        <Card title="Cobro">
          <div className="field">
            <label htmlFor="chk-habilitada">Cobro de la membresía</label>
            <label className="toggle-switch">
              <input id="chk-habilitada" type="checkbox" checked={form.habilitada} onChange={(e) => setForm((f) => ({ ...f, habilitada: e.target.checked }))} />
              <span className="slider"></span>
            </label>
            <p className="field__hint">{form.habilitada ? 'Encendido: desde la fecha de inicio, las cuentas sin pago vigente dejan de verse.' : 'Apagado: nadie queda suspendido, sin importar la fecha.'}</p>
          </div>
          <div className="two-cols">
            <Field label="El cobro empieza el" hint="Hasta ese día todos están al día (mes gratis para todos)." error={errores.cobroDesde}>
              <input type="date" value={form.cobroDesde} onChange={cambiar('cobroDesde')} />
            </Field>
            <Field label="Días gratis de cuentas nuevas" hint={`Entre ${LIMITES.diasGratisNuevas.min} y ${LIMITES.diasGratisNuevas.max}. Se dan una vez por cuenta y por rol.`} error={errores.diasGratisNuevas}>
              <input type="text" inputMode="numeric" value={form.diasGratisNuevas} onChange={cambiar('diasGratisNuevas')} />
            </Field>
            <Field label="Precio de la tienda (S/)" hint="Ej.: 10 o 10.50" error={errores.precioTienda}>
              <input type="text" inputMode="decimal" value={form.precioTienda} onChange={cambiar('precioTienda')} />
            </Field>
            <Field label="Precio del taxi (S/)" hint="Pueden ser iguales." error={errores.precioTaxi}>
              <input type="text" inputMode="decimal" value={form.precioTaxi} onChange={cambiar('precioTaxi')} />
            </Field>
            <Field label="Duración de cada pago (días)" hint={`Entre ${LIMITES.duracionDias.min} y ${LIMITES.duracionDias.max}.`} error={errores.duracionDias}>
              <input type="text" inputMode="numeric" value={form.duracionDias} onChange={cambiar('duracionDias')} />
            </Field>
            <Field label="Días de gracia" hint={`Entre ${LIMITES.graciaDias.min} y ${LIMITES.graciaDias.max}. 0 = sin gracia.`} error={errores.graciaDias}>
              <input type="text" inputMode="numeric" value={form.graciaDias} onChange={cambiar('graciaDias')} />
            </Field>
          </div>
        </Card>

        <Card title="Datos de pago">
          <Field label="Nombre del beneficiario" hint="Lo ve quien paga. Solo el nombre, sin números de teléfono." error={errores.beneficiario}>
            <input type="text" maxLength={LIMITES.nombre.max} value={form.beneficiario} onChange={cambiar('beneficiario')} />
          </Field>
          <Field label="Instrucciones de pago (opcional)" hint={`Hasta ${LIMITES.instrucciones.max} letras. Sin números de teléfono.`} error={errores.instrucciones}>
            <textarea rows="3" maxLength={LIMITES.instrucciones.max} value={form.instrucciones} onChange={cambiar('instrucciones')} />
          </Field>
          <Field label="QR de Yape" hint="Sube la imagen del QR. No debe mostrar tu número de celular. Se reduce sola para que pese poco." error={errores.qrYape || qrEstado.error}>
            <input type="file" accept="image/*" onChange={elegirQr} disabled={qrEstado.cargando} />
          </Field>
          {qrEstado.cargando && <p className="cell-empty" role="status">Procesando la imagen…</p>}
          {form.qrYape && (
            <div className="qr-vista">
              <img src={aSrc(form.qrYape)} alt="Vista previa del QR de Yape" className="qr-vista__img" />
              <p className="cell-muted">Tamaño guardado: {peso} mil de {TOPE_IMAGEN / 1000} mil caracteres.</p>
              <Button variant="text" icon={Trash2} className="btn--text-danger" onClick={() => setForm((f) => ({ ...f, qrYape: '' }))}>Quitar el QR</Button>
            </div>
          )}
          <p className="cell-muted"><ImageUp size={14} aria-hidden="true" /> Antes de encender el cobro, prueba el QR pagando con otra cuenta de Yape.</p>
        </Card>

        {errorGuardar && !confirmar && <p className="cell-error" role="alert">{errorGuardar}</p>}
        <div className="toolbar toolbar--start">
          <Button variant="primary" icon={Save} type="submit" loading={guardando && !confirmar}>{guardando && !confirmar ? 'Guardando…' : 'Guardar configuración'}</Button>
        </div>
      </form>

      <Sincronizar />

      {confirmar && (
        <ConfirmarCobro
          config={confirmar.config}
          vencerian={vencerian}
          ahora={ahora}
          guardando={guardando}
          error={errorGuardar}
          onCancelar={() => { setConfirmar(null); setErrorGuardar(''); }}
          onConfirmar={() => guardar(confirmar)}
        />
      )}
    </div>
  );
};

export default Configuracion;
