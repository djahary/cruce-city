import { useCallback, useEffect, useRef, useState } from 'react';
import { CircleCheck, RefreshCw } from 'lucide-react';
import { Button, PageHeader } from '../components/ui';
import { PAGINA_REPORTES, cambiarEstado, leerReporte, leerReportes, mensajeDeError } from '../reportes/repositorio';
import { FILTROS_INICIALES } from '../reportes/filtros';
import { ajustar, recontar } from '../reportes/contadorStore';
import { useContadorNuevos } from '../reportes/useContadorNuevos';
import { fechaHoraLima } from '../version/codigo';
import Filtros from './reportes/Filtros';
import ListaReportes from './reportes/ListaReportes';
import DetalleReporte from './reportes/DetalleReporte';
import ConfirmarResolver from './reportes/ConfirmarResolver';

// Bandeja de reportes de problemas de la app (spec 025): lo que los vecinos mandan desde Perfil › Reportar un problema.
// Lee `reportes_app` de 20 en 20 con filtros de estado y categoría. Al abrir un reporte nuevo se marca «visto» solo (decisión 0019);
// «Marcar como resuelto» borra su captura en la misma transacción. Sin tiempo real: Actualizar y el contador del menú.

const LISTA_CARGANDO = { estado: 'cargando', reportes: [], siguiente: null, cargandoMas: false, error: '' };

const ReportesApp = () => {
  const nuevos = useContadorNuevos();
  const [filtros, setFiltros] = useState(FILTROS_INICIALES);
  const [lista, setLista] = useState(LISTA_CARGANDO);
  const [abierto, setAbierto] = useState(null);
  const [aviso, setAviso] = useState('');
  const [confirmando, setConfirmando] = useState(false);
  const [guardando, setGuardando] = useState(false);
  const [marcando, setMarcando] = useState(false); // el «visto» automático sigue en curso
  const [errorCambio, setErrorCambio] = useState('');
  const [exito, setExito] = useState('');
  const peticion = useRef(0); // descarta respuestas de un filtro que ya no es el actual

  const cargar = useCallback((f) => {
    const mia = ++peticion.current;
    leerReportes(f)
      .then(({ reportes, siguiente }) => { if (mia === peticion.current) setLista({ estado: 'listo', reportes, siguiente, cargandoMas: false, error: '' }); })
      .catch((error) => {
        console.error('Error leyendo los reportes:', error);
        if (mia === peticion.current) setLista({ estado: 'error', reportes: [], siguiente: null, cargandoMas: false, error: mensajeDeError(error) });
      });
  }, []);

  useEffect(() => { cargar(filtros); }, [cargar, filtros]);

  const cambiarFiltros = (nuevo) => { setLista(LISTA_CARGANDO); setFiltros(nuevo); };
  const actualizar = () => { setLista(LISTA_CARGANDO); cargar(filtros); recontar(); };
  const masReportes = () => {
    setLista((l) => ({ ...l, cargandoMas: true }));
    const mia = peticion.current;
    leerReportes(filtros, lista.siguiente)
      .then(({ reportes, siguiente }) => {
        if (mia === peticion.current) setLista((l) => ({ estado: 'listo', reportes: [...l.reportes, ...reportes], siguiente, cargandoMas: false, error: '' }));
      })
      .catch((error) => {
        console.error('Error leyendo más reportes:', error);
        if (mia === peticion.current) setLista((l) => ({ ...l, cargandoMas: false, estado: 'error', error: mensajeDeError(error) }));
      });
  };

  /** Pone al día un reporte en la lista y en el detalle abierto (`cambios` = campos nuevos). */
  const aplicar = (id, cambios) => {
    setLista((l) => ({ ...l, reportes: l.reportes.map((r) => (r.id === id ? { ...r, ...cambios } : r)) }));
    setAbierto((a) => (a && a.id === id ? { ...a, ...cambios } : a));
  };
  /** Lo que dice el servidor ahora (tras un conflicto): detalle y lista al día. */
  const releer = async (id) => {
    try { const r = await leerReporte(id); if (r) aplicar(id, r); } catch (error) { console.error('Error releyendo el reporte:', error); }
  };

  const marcarVisto = async (r) => {
    setMarcando(true);
    try {
      await cambiarEstado({ reporte: r, nuevoEstado: 'visto' });
      aplicar(r.id, { estado: 'visto', actualizadoEn: Date.now() });
      ajustar(-1);
    } catch (error) {
      console.error('Error marcando como visto:', error);
      setAviso(`No se pudo marcar como visto. ${error.message}`);
      if (error.codigo === 'conflicto') releer(r.id);
    } finally {
      setMarcando(false);
    }
  };

  // «Visto» automático (decisión 0019): solo si al abrir está en `nuevo`; no bloquea la lectura.
  const abrir = (r) => {
    setAbierto(r); setAviso(''); setConfirmando(false); setErrorCambio('');
    if (r.estado === 'nuevo') marcarVisto(r);
  };
  const cerrar = () => { if (!guardando) { setAbierto(null); setConfirmando(false); setErrorCambio(''); } };

  const resolver = async () => {
    const r = abierto;
    setGuardando(true);
    setErrorCambio('');
    try {
      await cambiarEstado({ reporte: r, nuevoEstado: 'resuelto' });
      if (r.estado === 'nuevo') ajustar(-1);
      setLista((l) => ({
        ...l,
        reportes: ['todos', 'resuelto'].includes(filtros.estado)
          ? l.reportes.map((x) => (x.id === r.id ? { ...x, estado: 'resuelto', actualizadoEn: Date.now() } : x))
          : l.reportes.filter((x) => x.id !== r.id),
      }));
      setAbierto(null);
      setConfirmando(false);
      setExito(`Reporte de ${r.nombre || 'un vecino'} marcado como resuelto${r.tieneCaptura ? '; se borró su captura' : ''}.`);
    } catch (error) {
      console.error('Error resolviendo el reporte:', error);
      setErrorCambio(error.message);
      setConfirmando(false);
      if (error.codigo === 'conflicto') releer(r.id);
    } finally {
      setGuardando(false);
    }
  };

  const pie = abierto && (
    <>
      {abierto.estado === 'resuelto' && <span className="cell-muted">Resuelto el {fechaHoraLima(abierto.actualizadoEn)}: ya no se puede cambiar.</span>}
      <Button variant="secondary" onClick={cerrar}>Cerrar</Button>
      {abierto.estado !== 'resuelto' && !confirmando && <Button variant="success" icon={CircleCheck} disabled={marcando} onClick={() => { setConfirmando(true); setErrorCambio(''); }}>Marcar como resuelto</Button>}
    </>
  );

  return (
    <div>
      <PageHeader
        title="Reportes de la app"
        subtitle="Lo que mandan los vecinos desde Perfil › Reportar un problema."
        actions={<Button variant="secondary" icon={RefreshCw} onClick={actualizar} loading={lista.estado === 'cargando'}>Actualizar</Button>}
      />
      {exito && (
        <div className="note reporte-exito" role="status">
          <p><CircleCheck size={18} aria-hidden="true" /> {exito}</p>
          <Button variant="secondary" onClick={() => setExito('')}>Entendido</Button>
        </div>
      )}
      <Filtros filtros={filtros} onCambio={cambiarFiltros} nuevos={nuevos} />
      <div role="tabpanel" id="reportes-panel" aria-labelledby={`reportes-tab-${filtros.estado}`}>
        <ListaReportes
          estado={lista.estado} reportes={lista.reportes} filtros={filtros} error={lista.error}
          hayMas={lista.siguiente !== null && lista.reportes.length >= PAGINA_REPORTES}
          cargandoMas={lista.cargandoMas} onAbrir={abrir} onMas={masReportes} onReintentar={actualizar}
        />
      </div>

      {abierto && (
        <DetalleReporte
          key={abierto.id} reporte={abierto} onCerrar={cerrar} pie={pie} aviso={aviso}
          contenidoExtra={(
            <>
              {errorCambio && <p className="error-message reporte-aviso" role="alert">{errorCambio}</p>}
              {confirmando && <ConfirmarResolver reporte={abierto} publicando={guardando} onCancelar={() => setConfirmando(false)} onConfirmar={resolver} />}
            </>
          )}
        />
      )}
    </div>
  );
};

export default ReportesApp;
