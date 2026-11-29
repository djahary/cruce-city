import { useCallback, useEffect, useMemo, useState } from 'react';
import { CalendarPlus, Clock, RefreshCw, TriangleAlert, Wallet, Inbox } from 'lucide-react';
import toast from 'react-hot-toast';
import { Bento, Button, PageHeader, Tile } from '../components/ui';
import { escucharPendientes, leerConfig, leerCuentasConRol } from '../membresia/repositorio';
import { clasificarCuentas, cuentasConRol, fechaLima, reciboTexto, resumenCobro } from '../membresia/vigencia';
import { useAhora } from '../membresia/useAhora';
import Pendientes from './membresia/Pendientes';
import ModalConstancia from './membresia/ModalConstancia';
import Cuentas from './membresia/Cuentas';
import AjustarDias from './membresia/AjustarDias';
import Historial from './membresia/Historial';
import Configuracion from './membresia/Configuracion';
import { ConfirmarAprobacion, FormularioRechazo, ResultadoAprobacion } from './membresia/AccionesPago';
import { rolTexto } from './membresia/formato';

// Membresías de tienda y taxi (spec 023). Cobro por QR de Yape: el vecino paga, envía su constancia y aquí se aprueba o se rechaza.
// Contrato de campos: sdd/specs/023-membresia/spec.md. Fórmulas: src/membresia/vigencia.js (con pruebas).

const PESTANAS = [
  { id: 'pendientes', texto: 'Pendientes' },
  { id: 'pronto', texto: 'Vencen pronto' },
  { id: 'vencidas', texto: 'Vencidas' },
  { id: 'historial', texto: 'Historial' },
  { id: 'config', texto: 'Configuración' },
];

const Membresias = () => {
  const ahora = useAhora();
  const [pestana, setPestana] = useState('pendientes');
  const [cfg, setCfg] = useState({ estado: 'cargando', config: null, cobro: null });
  const [pendientes, setPendientes] = useState({ estado: 'cargando', lista: [] });
  const [usuarios, setUsuarios] = useState({ estado: 'cargando', lista: [] });
  const [recargaHistorial, setRecargaHistorial] = useState(0);
  const [abierto, setAbierto] = useState(null); // pago cuya constancia se ve
  const [accion, setAccion] = useState(null); // { tipo: 'aprobar' | 'rechazar' | 'resultado' | 'ajustar', ... }

  const cargarConfig = useCallback(() => {
    leerConfig()
      .then(({ config, cobro }) => setCfg({ estado: 'listo', config, cobro }))
      .catch((error) => { console.error('Error leyendo la configuración de la membresía:', error); setCfg({ estado: 'error', config: null, cobro: null }); });
  }, []);
  const cargarUsuarios = useCallback(() => {
    leerCuentasConRol()
      .then((lista) => setUsuarios({ estado: 'listo', lista }))
      .catch((error) => { console.error('Error leyendo las cuentas con rol:', error); setUsuarios({ estado: 'error', lista: [] }); });
  }, []);

  useEffect(() => { cargarConfig(); cargarUsuarios(); }, [cargarConfig, cargarUsuarios]);

  useEffect(() => escucharPendientes(
    (lista) => setPendientes({ estado: 'listo', lista }),
    (error) => { console.error('Error leyendo los pagos pendientes:', error); setPendientes({ estado: 'error', lista: [] }); },
  ), []);

  const actualizar = () => {
    setCfg({ estado: 'cargando', config: null, cobro: null });
    setUsuarios({ estado: 'cargando', lista: [] });
    cargarConfig();
    cargarUsuarios();
    setRecargaHistorial((n) => n + 1);
  };

  const cuentas = useMemo(() => cuentasConRol(usuarios.lista), [usuarios.lista]);
  const { pronto, vencidas } = useMemo(() => clasificarCuentas(cuentas, cfg.config, ahora), [cuentas, cfg.config, ahora]);
  const cobro = resumenCobro(cfg.config, ahora);
  const listoCuentas = usuarios.estado === 'listo' && cfg.estado === 'listo';

  // Aprobar y Rechazar cierran la constancia y abren su propio diálogo (dos modales a la vez estorban al foco y al teclado).
  const iniciarAprobacion = (pago, periodo) => { setAbierto(null); setAccion({ tipo: 'aprobar', pago, periodo }); };
  const iniciarRechazo = (pago) => { setAbierto(null); setAccion({ tipo: 'rechazar', pago }); };

  const terminoAprobacion = (r) => {
    cargarUsuarios();
    setRecargaHistorial((n) => n + 1);
    if (r.ok) {
      setAccion(null);
      toast.success(`Pago aprobado: recibo ${reciboTexto(r.paso1.numero)}. ${r.pago.nombre || 'El vecino'} queda vigente hasta el ${fechaLima(r.aplicado.venceMs)}.${r.aplicado.avisado ? '' : ' No se pudo avisar al vecino en su bandeja.'}${r.aplicado.copias.choferPendiente ? ' El chofer reaparecerá en cuanto su app envíe su posición.' : ''}`, { duration: 8000 });
    } else {
      setAccion({ tipo: 'resultado', resultado: r });
    }
  };
  const terminoRechazo = ({ pago, avisado }) => {
    setAccion(null);
    setRecargaHistorial((n) => n + 1);
    toast.success(`Pago de ${pago.nombre || 'este vecino'} rechazado.${avisado ? '' : ' No se pudo avisar al vecino en su bandeja.'}`);
  };
  const terminoAjuste = ({ cuenta, dias, resultado, advertencia }) => {
    setAccion(null);
    cargarUsuarios();
    setRecargaHistorial((n) => n + 1);
    if (advertencia) { toast.error(advertencia, { duration: 9000 }); return; }
    toast.success(`${dias > 0 ? `Se sumaron ${dias}` : `Se restaron ${-dias}`} día(s) a ${cuenta.nombre} (${rolTexto(cuenta.rol)}). ${resultado.venceNuevo ? `Vigente hasta el ${fechaLima(resultado.venceNuevo)}.` : 'Quedó sin membresía.'}${resultado.copias?.choferEliminado ? ' Quedó sin vigencia: se quitó de los choferes activos.' : ''}`, { duration: 7000 });
  };
  const terminoReaplicar = ({ pago, aplicado }) => {
    cargarUsuarios();
    setRecargaHistorial((n) => n + 1);
    toast.success(`Recibo ${reciboTexto(pago.reciboNumero)} reaplicado: ${pago.nombre} queda vigente hasta el ${fechaLima(aplicado.venceMs)}.`);
  };

  const conteo = (id) => (id === 'pendientes' ? (pendientes.estado === 'listo' ? ` (${pendientes.lista.length})` : '')
    : id === 'pronto' ? (listoCuentas ? ` (${pronto.length})` : '')
      : id === 'vencidas' ? (listoCuentas ? ` (${vencidas.length})` : '') : '');

  const panelCuentas = (tipo, filas) => (
    cfg.estado === 'cargando' || usuarios.estado === 'cargando' ? <p className="cell-empty" role="status">Cargando cuentas...</p>
      : usuarios.estado === 'error' ? <p className="cell-error" role="alert">No se pudieron leer las cuentas. <Button variant="text" onClick={actualizar}>Reintentar</Button></p>
        : <Cuentas tipo={tipo} filas={filas} config={cfg.config} ahora={ahora} onAjustar={(fila) => setAccion({ tipo: 'ajustar', inicial: fila })} />
  );

  return (
    <div>
      <PageHeader
        title="Membresías"
        subtitle="Pagos de vendedores y choferes, vencimientos y configuración del cobro."
        actions={
          <>
            <Button variant="secondary" icon={CalendarPlus} onClick={() => setAccion({ tipo: 'ajustar', inicial: null })} disabled={!listoCuentas}>Ajustar días</Button>
            <Button variant="secondary" icon={RefreshCw} onClick={actualizar}>Actualizar</Button>
          </>
        }
      />

      {cfg.estado === 'error' && (
        <p className="cell-error" role="alert">
          No se pudo leer la configuración de la membresía. <Button variant="text" onClick={actualizar}>Reintentar</Button>
        </p>
      )}

      <Bento aria-label="Resumen de membresías">
        <Tile variant="dato" span={3} icon={Inbox} value={pendientes.estado === 'listo' ? pendientes.lista.length : '…'} title="Pendientes de aprobar" onClick={() => setPestana('pendientes')} />
        <Tile variant="dato" span={3} icon={Clock} value={listoCuentas ? pronto.length : '…'} title="Vencen pronto" text="En los próximos 7 días" onClick={() => setPestana('pronto')} />
        <Tile variant="dato" span={3} icon={TriangleAlert} value={listoCuentas ? vencidas.length : '…'} title="Vencidas" onClick={() => setPestana('vencidas')} />
        <Tile variant="dato" span={3} icon={Wallet} value={cfg.estado === 'listo' ? cobro.valor : '…'} title="Cobro" text={cfg.estado === 'listo' ? cobro.texto : undefined} />
      </Bento>

      <div className="tabs-container" role="tablist" aria-label="Secciones de membresías">
        {PESTANAS.map((t) => (
          <button
            key={t.id}
            id={`tab-${t.id}`}
            role="tab"
            aria-selected={pestana === t.id}
            aria-controls={`panel-${t.id}`}
            className={`tab-btn ${pestana === t.id ? 'active' : ''}`}
            onClick={() => setPestana(t.id)}
          >
            {t.texto}{conteo(t.id)}
          </button>
        ))}
      </div>

      <div role="tabpanel" id={`panel-${pestana}`} aria-labelledby={`tab-${pestana}`}>
        {pestana === 'pendientes' && (
          pendientes.estado === 'cargando' ? <p className="cell-empty" role="status">Cargando pagos...</p>
            : pendientes.estado === 'error' ? (
              <p className="cell-error" role="alert">No se pudieron leer los pagos. <Button variant="text" onClick={() => window.location.reload()}>Recargar la página</Button></p>
            ) : <Pendientes pagos={pendientes.lista} onVer={setAbierto} />
        )}
        {pestana === 'pronto' && panelCuentas('pronto', pronto)}
        {pestana === 'vencidas' && panelCuentas('vencidas', vencidas)}
        {pestana === 'historial' && <Historial cuentas={cuentas} recarga={recargaHistorial} onReaplicado={terminoReaplicar} />}
        {pestana === 'config' && (
          cfg.estado === 'cargando' ? <p className="cell-empty" role="status">Cargando configuración...</p>
            : cfg.estado === 'error' ? <p className="cell-error" role="alert">No se pudo leer la configuración. <Button variant="text" onClick={actualizar}>Reintentar</Button></p>
              : <Configuracion config={cfg.config} cobro={cfg.cobro} cuentas={cuentas} ahora={ahora} onGuardado={actualizar} />
        )}
      </div>

      {abierto && (
        <ModalConstancia key={abierto.id} pago={abierto} config={cfg.config} ahora={ahora} onCerrar={() => setAbierto(null)} onAprobar={iniciarAprobacion} onRechazar={iniciarRechazo} />
      )}
      {accion?.tipo === 'aprobar' && <ConfirmarAprobacion key={accion.pago.id} pago={accion.pago} periodo={accion.periodo} onCancelar={() => setAccion(null)} onHecho={terminoAprobacion} />}
      {accion?.tipo === 'rechazar' && <FormularioRechazo key={accion.pago.id} pago={accion.pago} onCancelar={() => setAccion(null)} onHecho={terminoRechazo} />}
      {accion?.tipo === 'resultado' && <ResultadoAprobacion resultado={accion.resultado} onCerrar={() => setAccion(null)} onHecho={terminoAprobacion} />}
      {accion?.tipo === 'ajustar' && <AjustarDias cuentas={cuentas} inicial={accion.inicial} config={cfg.config} ahora={ahora} onCancelar={() => setAccion(null)} onHecho={terminoAjuste} />}
    </div>
  );
};

export default Membresias;
