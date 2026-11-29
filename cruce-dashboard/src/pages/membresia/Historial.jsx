import { useCallback, useEffect, useMemo, useState } from 'react';
import { FileText, RefreshCw, Search } from 'lucide-react';
import { Badge, Button, EmptyState, Modal, Table, tonoDeEstado } from '../../components/ui';
import { aplicarPago, buscarPagos, leerAjustesDe, leerHistorialAjustes, leerHistorialPagos, leerPagosAprobadosDe, mensajeDeError } from '../../membresia/repositorio';
import { debeReaplicar, fechaHoraLima, fechaLima, leerBusqueda, reciboTexto } from '../../membresia/vigencia';
import { rolTexto, soles } from './formato';

/** Constancia interna que ve el vecino en su tarjeta de Membresía: aquí se ve igual para poder comprobarla. */
const ModalRecibo = ({ pago, onCerrar }) => (
  <Modal title={`Recibo ${reciboTexto(pago.reciboNumero)}`} size="sm" onClose={onCerrar} footer={<Button variant="secondary" onClick={onCerrar}>Cerrar</Button>}>
    <dl className="data-grid">
      <div className="data-item"><dt>N.º de recibo</dt><dd>{reciboTexto(pago.reciboNumero)}</dd></div>
      <div className="data-item"><dt>Fecha</dt><dd>{fechaLima(pago.aprobadoEn)}</dd></div>
      <div className="data-item"><dt>Nombre</dt><dd>{pago.nombre}</dd></div>
      <div className="data-item"><dt>Rol</dt><dd>{rolTexto(pago.rol)}</dd></div>
      <div className="data-item full-width"><dt>Periodo cubierto</dt><dd>del {fechaLima(pago.periodoDesde)} al {fechaLima(pago.periodoHasta)}</dd></div>
      <div className="data-item"><dt>Monto</dt><dd>{soles(pago.monto)}</dd></div>
      <div className="data-item"><dt>Código</dt><dd>{pago.codigo}</dd></div>
      <div className="data-item"><dt>N.º de operación</dt><dd>{pago.operacion}</dd></div>
      <div className="data-item"><dt>Beneficiario</dt><dd>{pago.beneficiario || '—'}</dd></div>
    </dl>
    <p className="cell-muted">Constancia interna. No es un comprobante de SUNAT.</p>
  </Modal>
);

/**
 * Reaplicar: repite el paso 2 de una aprobación (copiar el vencimiento) sin sumar días. Antes comprueba que sea el último pago
 * aprobado de la cuenta y que no haya ajustes posteriores, para no deshacer un ajuste manual. Se monta una vez por pago.
 */
const ReaplicarPago = ({ pago, venceX, onCancelar, onHecho }) => {
  const [estado, setEstado] = useState({ fase: 'revisando' });
  const [guardando, setGuardando] = useState(false);
  const [error, setError] = useState('');

  useEffect(() => {
    let vigente = true;
    Promise.all([leerPagosAprobadosDe(pago.uid, pago.rol), leerAjustesDe(pago.uid)])
      .then(([aprobados, ajustes]) => {
        if (!vigente) return;
        const ultimo = aprobados.reduce((m, p) => ((p.reciboNumero || 0) > (m.reciboNumero || 0) ? p : m), aprobados[0] || pago);
        const posteriores = ajustes.some((a) => a.rol === pago.rol && a.fecha > pago.aprobadoEn);
        const puede = debeReaplicar({ pago, esUltimoAprobado: ultimo.id === pago.id, venceX, hayAjustesPosteriores: posteriores });
        let motivo = '';
        if (!puede) motivo = ultimo.id !== pago.id ? 'hay un pago aprobado más reciente de esta cuenta.' : posteriores ? 'hay un ajuste manual posterior: reaplicar lo deshacería.' : 'la cuenta ya llegó al fin de este periodo.';
        setEstado({ fase: puede ? 'listo' : 'no', motivo });
      })
      .catch((e) => { console.error('Error revisando el pago:', e); if (vigente) setEstado({ fase: 'error' }); });
    return () => { vigente = false; };
  }, [pago, venceX]);

  const reaplicar = async () => {
    setGuardando(true);
    setError('');
    try {
      const aplicado = await aplicarPago({ uid: pago.uid, rol: pago.rol, periodoHasta: pago.periodoHasta, numero: pago.reciboNumero });
      onHecho({ pago, aplicado });
    } catch (e) {
      setError(mensajeDeError(e));
      setGuardando(false);
    }
  };

  return (
    <Modal
      title={`¿Reaplicar el recibo ${reciboTexto(pago.reciboNumero)}?`}
      size="sm"
      onClose={guardando ? () => {} : onCancelar}
      footer={
        <>
          <Button variant="secondary" onClick={onCancelar} disabled={guardando}>Cancelar</Button>
          <Button variant="primary" icon={RefreshCw} loading={guardando} disabled={estado.fase !== 'listo'} onClick={reaplicar}>{guardando ? 'Reaplicando…' : 'Reaplicar'}</Button>
        </>
      }
    >
      <p className="cell-muted modal-lead">
        El pago de {pago.nombre} ya figura aprobado, pero su vencimiento no llegó al {fechaLima(pago.periodoHasta)}. Reaplicar termina de copiarlo; no suma días otra vez.
      </p>
      {estado.fase === 'revisando' && <p className="cell-empty" role="status">Revisando…</p>}
      {estado.fase === 'no' && <p className="cell-error" role="alert">No se puede reaplicar: {estado.motivo}</p>}
      {estado.fase === 'error' && <p className="cell-error" role="alert">No se pudo revisar la cuenta. Vuelve a intentar.</p>}
      {error && <p className="cell-error" role="alert">{error}</p>}
    </Modal>
  );
};

const PERIODO = (p) => (p.periodoDesde && p.periodoHasta ? `${fechaLima(p.periodoDesde)} – ${fechaLima(p.periodoHasta)}` : '—');

/** Historial: pagos resueltos y ajustes (manuales y regalos), de 20 en 20, con buscador. */
const Historial = ({ cuentas, recarga, onReaplicado }) => {
  const [vista, setVista] = useState('pagos');
  const [texto, setTexto] = useState('');
  const [pagos, setPagos] = useState({ estado: 'cargando', lista: [], cursor: null, hayMas: false, cargandoMas: false });
  const [ajustes, setAjustes] = useState({ estado: 'cargando', lista: [], cursor: null, hayMas: false, cargandoMas: false });
  const [busqueda, setBusqueda] = useState(null); // { texto, estado, lista }
  const [recibo, setRecibo] = useState(null);
  const [reaplicando, setReaplicando] = useState(null);

  const cargarPagos = useCallback((cursor = null) => {
    leerHistorialPagos(cursor)
      .then((r) => setPagos((a) => ({ estado: 'listo', lista: [...(cursor ? a.lista : []), ...r.pagos], cursor: r.cursor, hayMas: r.hayMas, cargandoMas: false })))
      .catch((e) => { console.error('Error leyendo el historial de pagos:', e); setPagos((a) => ({ ...a, estado: cursor ? a.estado : 'error', cargandoMas: false })); });
  }, []);
  const cargarAjustes = useCallback((cursor = null) => {
    leerHistorialAjustes(cursor)
      .then((r) => setAjustes((a) => ({ estado: 'listo', lista: [...(cursor ? a.lista : []), ...r.ajustes], cursor: r.cursor, hayMas: r.hayMas, cargandoMas: false })))
      .catch((e) => { console.error('Error leyendo el historial de ajustes:', e); setAjustes((a) => ({ ...a, estado: cursor ? a.estado : 'error', cargandoMas: false })); });
  }, []);

  useEffect(() => { cargarPagos(); cargarAjustes(); }, [cargarPagos, cargarAjustes, recarga]);

  const masPagos = () => { setPagos((a) => ({ ...a, cargandoMas: true })); cargarPagos(pagos.cursor); };
  const masAjustes = () => { setAjustes((a) => ({ ...a, cargandoMas: true })); cargarAjustes(ajustes.cursor); };
  const reintentar = () => {
    if (vista === 'pagos') { setPagos((a) => ({ ...a, estado: 'cargando' })); cargarPagos(); } else { setAjustes((a) => ({ ...a, estado: 'cargando' })); cargarAjustes(); }
  };

  const nombres = useMemo(() => new Map(cuentas.map((c) => [c.uid, c.nombre])), [cuentas]);
  const venceDe = useMemo(() => new Map(cuentas.map((c) => [`${c.uid}|${c.rol}`, c.venceX])), [cuentas]);

  const q = leerBusqueda(texto);
  const buscar = (e) => {
    e.preventDefault();
    const b = leerBusqueda(texto);
    if (b.tipo === 'vacio' || b.tipo === 'nombre') { setBusqueda(null); return; }
    setBusqueda({ texto, estado: 'cargando', lista: [] });
    buscarPagos(b)
      .then((lista) => setBusqueda({ texto, estado: 'listo', lista }))
      .catch((err) => { console.error('Error buscando pagos:', err); setBusqueda({ texto, estado: 'error', lista: [] }); });
  };
  const limpiar = () => { setTexto(''); setBusqueda(null); };

  const delNombre = (lista, get) => (q.tipo === 'nombre' ? lista.filter((x) => get(x).toLowerCase().includes(q.valor.toLowerCase())) : lista);
  const pagosVisibles = busqueda
    ? busqueda.lista
    : delNombre(pagos.lista.filter((p) => p.estado !== 'Pendiente'), (p) => p.nombre);
  const ajustesVisibles = delNombre(ajustes.lista, (a) => nombres.get(a.uid) || '');
  const estadoLista = vista === 'pagos' ? (busqueda ? busqueda.estado : pagos.estado) : ajustes.estado;

  return (
    <div>
      <div className="segmented" role="group" aria-label="Qué historial ver">
        <button type="button" aria-pressed={vista === 'pagos'} className={vista === 'pagos' ? 'is-on' : ''} onClick={() => setVista('pagos')}>Pagos resueltos</button>
        <button type="button" aria-pressed={vista === 'ajustes'} className={vista === 'ajustes' ? 'is-on' : ''} onClick={() => setVista('ajustes')}>Ajustes y regalos</button>
      </div>

      <form className="search-bar" role="search" onSubmit={buscar}>
        <Search size={20} aria-hidden="true" />
        <input
          type="search"
          aria-label="Buscar por nombre, código, recibo o número de operación"
          placeholder={vista === 'pagos' ? 'Nombre, código CC-…, recibo R-000123 o operación de 8 dígitos' : 'Nombre del vecino'}
          value={texto}
          onChange={(e) => { setTexto(e.target.value); if (busqueda) setBusqueda(null); }}
        />
        {vista === 'pagos' && (q.tipo === 'recibo' || q.tipo === 'codigo' || q.tipo === 'operacion') && <Button type="submit" variant="secondary">Buscar</Button>}
        {(texto || busqueda) && <Button variant="text" onClick={limpiar}>Limpiar</Button>}
      </form>

      {estadoLista === 'cargando' ? <p className="cell-empty" role="status">Cargando historial...</p>
        : estadoLista === 'error' ? <p className="cell-error" role="alert">No se pudo leer el historial. <Button variant="text" onClick={reintentar}>Reintentar</Button></p>
          : vista === 'pagos' ? (
            pagosVisibles.length === 0 ? (
              <div className="card"><EmptyState icon={FileText} title={busqueda || texto ? 'No se encontró ningún pago' : 'Todavía no hay pagos resueltos'} text={busqueda || texto ? 'Prueba con otro nombre, código, recibo o número de operación.' : 'Los pagos aprobados y rechazados aparecerán aquí.'} /></div>
            ) : (
              <>
                <Table caption="Pagos de membresía resueltos">
                  <thead>
                    <tr>
                      <th scope="col">Recibo</th><th scope="col">Fecha</th><th scope="col">Vecino</th><th scope="col">Rol</th><th scope="col">Monto</th>
                      <th scope="col">Periodo</th><th scope="col">Estado</th><th scope="col">Acciones</th>
                    </tr>
                  </thead>
                  <tbody>
                    {pagosVisibles.map((p) => {
                      const venceX = venceDe.get(`${p.uid}|${p.rol}`);
                      const falta = p.estado === 'Aprobado' && venceX !== undefined && venceX < p.periodoHasta;
                      return (
                        <tr key={p.id}>
                          <td className="cell-strong">{p.reciboNumero ? reciboTexto(p.reciboNumero) : '—'}</td>
                          <td>{fechaHoraLima(p.aprobadoEn || p.creadoEn)}</td>
                          <td>{p.nombre}</td>
                          <td><Badge tone="accent">{rolTexto(p.rol)}</Badge></td>
                          <td>{soles(p.monto)}</td>
                          <td>{PERIODO(p)}</td>
                          <td>
                            <Badge tone={tonoDeEstado(p.estado)}>{p.estado}</Badge>
                            {p.estado === 'Rechazado' && p.motivo && <p className="cell-muted">{p.motivo}</p>}
                            {falta && <p className="cell-error">Falta terminar de aplicar</p>}
                          </td>
                          <td>
                            <div className="row-actions">
                              {p.estado === 'Aprobado' && <Button variant="text" icon={FileText} onClick={() => setRecibo(p)} aria-label={`Ver recibo ${reciboTexto(p.reciboNumero)} de ${p.nombre}`}>Ver recibo</Button>}
                              {falta && <Button variant="text" icon={RefreshCw} onClick={() => setReaplicando(p)} aria-label={`Reaplicar el recibo ${reciboTexto(p.reciboNumero)} de ${p.nombre}`}>Reaplicar</Button>}
                            </div>
                          </td>
                        </tr>
                      );
                    })}
                  </tbody>
                </Table>
                {!busqueda && pagos.hayMas && <div className="toolbar"><Button variant="secondary" loading={pagos.cargandoMas} onClick={masPagos}>Cargar más pagos</Button></div>}
              </>
            )
          ) : (
            ajustesVisibles.length === 0 ? (
              <div className="card"><EmptyState icon={FileText} title={texto ? 'No se encontró ningún ajuste' : 'Todavía no hay ajustes'} text="Los ajustes manuales y los regalos de bienvenida aparecerán aquí." /></div>
            ) : (
              <>
                <Table caption="Ajustes manuales y regalos de bienvenida">
                  <thead>
                    <tr><th scope="col">Fecha</th><th scope="col">Vecino</th><th scope="col">Rol</th><th scope="col">Tipo</th><th scope="col">Días</th><th scope="col">Motivo</th><th scope="col">Vencimiento</th></tr>
                  </thead>
                  <tbody>
                    {ajustesVisibles.map((a) => (
                      <tr key={a.id}>
                        <td>{fechaHoraLima(a.fecha)}</td>
                        <td>{nombres.get(a.uid) || `Cuenta ${a.uid.slice(0, 6)}`}</td>
                        <td><Badge tone="accent">{rolTexto(a.rol)}</Badge></td>
                        <td><Badge tone={a.tipo === 'regalo' ? 'info' : 'neutral'}>{a.tipo === 'regalo' ? 'Regalo' : 'Manual'}</Badge></td>
                        <td className="cell-strong">{a.dias > 0 ? `+${a.dias}` : a.dias}</td>
                        <td>{a.motivo}</td>
                        <td>{a.venceAnterior ? fechaLima(a.venceAnterior) : 'sin membresía'} → {a.venceNuevo ? fechaLima(a.venceNuevo) : 'sin membresía'}</td>
                      </tr>
                    ))}
                  </tbody>
                </Table>
                {ajustes.hayMas && <div className="toolbar"><Button variant="secondary" loading={ajustes.cargandoMas} onClick={masAjustes}>Cargar más ajustes</Button></div>}
              </>
            )
          )}

      {recibo && <ModalRecibo pago={recibo} onCerrar={() => setRecibo(null)} />}
      {reaplicando && (
        <ReaplicarPago
          key={reaplicando.id}
          pago={reaplicando}
          venceX={venceDe.get(`${reaplicando.uid}|${reaplicando.rol}`)}
          onCancelar={() => setReaplicando(null)}
          onHecho={(r) => { setReaplicando(null); onReaplicado(r); }}
        />
      )}
    </div>
  );
};

export default Historial;
