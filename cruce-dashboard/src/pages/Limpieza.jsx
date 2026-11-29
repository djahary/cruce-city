import { useCallback, useEffect, useRef, useState } from 'react';
import { RefreshCw } from 'lucide-react';
import toast from 'react-hot-toast';
import { Badge, Button, Modal, PageHeader, Table } from '../components/ui';
import { TIPOS, formatoCantidad, hayVencidos, mensajeDeConteo, mensajeDeLoteRechazado, textoDeConfirmacion, tipoDe } from '../limpieza/plazos';
import { borrarVencidos, contarVencidos } from '../limpieza/repositorio';
import { fechaHoraLima } from '../version/codigo';

// Limpieza de datos vencidos (spec 031): la ley obliga a borrar lo que ya pasó su plazo. Aquí se CUENTA por tipo (sin mostrar datos de nadie) y se BORRA por lotes.
// El corte de fechas que usa el panel es solo para contar y mostrar: al borrar, quien decide qué venció es el servidor (si un lote lleva algo que aún no
// venció, el servidor lo rechaza entero y aquí se avisa y no se sigue con los demás). Cada lote deja su entrada «limpieza_vencidos» en el Historial.

const Limpieza = () => {
  const [conteos, setConteos] = useState({ estado: 'cargando', porTipo: {}, cuando: null });
  const [destino, setDestino] = useState(null); // tipo que se va a borrar
  const [corriendo, setCorriendo] = useState(false);
  const [avance, setAvance] = useState({ borrados: 0, lotes: 0 });
  const [error, setError] = useState('');
  const vigente = useRef(true);

  const cargar = useCallback(() => contarVencidos(Date.now()), []);
  const contar = useCallback(() => {
    setConteos((c) => ({ ...c, estado: 'cargando' }));
    cargar()
      .then((lista) => { if (vigente.current) setConteos({ estado: 'listo', porTipo: Object.fromEntries(lista.map((x) => [x.id, x])), cuando: Date.now() }); })
      .catch((e) => { console.error('Error contando lo vencido:', e); if (vigente.current) setConteos({ estado: 'error', porTipo: {}, cuando: null }); });
  }, [cargar]);
  // La primera carga arranca en «cargando» (estado inicial), así que el efecto no cambia el estado antes de recibir los datos.
  useEffect(() => {
    vigente.current = true;
    cargar()
      .then((lista) => { if (vigente.current) setConteos({ estado: 'listo', porTipo: Object.fromEntries(lista.map((x) => [x.id, x])), cuando: Date.now() }); })
      .catch((e) => { console.error('Error contando lo vencido:', e); if (vigente.current) setConteos({ estado: 'error', porTipo: {}, cuando: null }); });
    return () => { vigente.current = false; };
  }, [cargar]);

  const abrir = (tipo) => { setDestino(tipo); setError(''); setAvance({ borrados: 0, lotes: 0 }); };
  const cerrar = () => { if (!corriendo) setDestino(null); };

  const borrar = async () => {
    setCorriendo(true);
    setError('');
    try {
      const r = await borrarVencidos(destino.id, { alAvanzar: setAvance });
      toast.success(r.borrados > 0 ? `Listo: ${formatoCantidad(r.borrados)} ${destino.unidad} en ${r.lotes} ${r.lotes === 1 ? 'lote' : 'lotes'}.` : 'No había nada vencido para borrar.', { duration: 7000 });
      setDestino(null);
    } catch (e) {
      console.error('Error en la limpieza:', e);
      setError(mensajeDeLoteRechazado(e.causa ?? e, e.borrados ?? 0));
    } finally {
      setCorriendo(false);
      contar();
    }
  };

  const celda = (tipo) => {
    const c = conteos.porTipo[tipo.id];
    if (conteos.estado === 'cargando' && !c) return <span className="cell-muted">Contando…</span>;
    if (!c) return <span className="cell-muted">—</span>;
    if (c.error) return <span className="cell-error" role="alert">{mensajeDeConteo(c.error)}</span>;
    return c.cantidad > 0 ? <Badge tone="warning">{formatoCantidad(c.cantidad)}</Badge> : <span className="cell-muted">Ninguno</span>;
  };
  const cantidadDe = (tipo) => conteos.porTipo[tipo.id]?.cantidad ?? 0;
  const lista = Object.values(conteos.porTipo);

  return (
    <div>
      <PageHeader
        title="Limpieza de datos vencidos"
        subtitle="Cada tipo de dato se guarda solo un tiempo. Aquí ves cuántos ya pasaron su plazo y los borras. No se muestra ningún dato de los vecinos."
        actions={<Button variant="secondary" icon={RefreshCw} onClick={contar} loading={conteos.estado === 'cargando'}>Actualizar</Button>}
      />
      {conteos.estado === 'error' && <p className="cell-error" role="alert">No se pudo contar lo vencido. <Button variant="text" onClick={contar}>Reintentar</Button></p>}
      {conteos.estado === 'listo' && lista.length > 0 && !hayVencidos(lista) && !lista.some((x) => x.error) && (
        <p className="cell-success" role="status">No hay datos vencidos. Revisa otra vez dentro de un mes.</p>
      )}
      <Table caption="Datos con plazo de conservación y cuántos ya lo pasaron">
        <thead>
          <tr><th scope="col">Dato</th><th scope="col">Plazo</th><th scope="col">Ya vencidos</th><th scope="col"><span className="sr-only">Acción</span></th></tr>
        </thead>
        <tbody>
          {TIPOS.map((t) => (
            <tr key={t.id}>
              <td className="cell-strong">{t.titulo}</td>
              <td>{t.plazo}</td>
              <td>{celda(t)}</td>
              <td>
                <Button variant="danger" onClick={() => abrir(t)} disabled={!(cantidadDe(t) > 0) || corriendo} aria-label={`Borrar vencidos: ${t.titulo}`}>Borrar vencidos</Button>
              </td>
            </tr>
          ))}
        </tbody>
      </Table>
      <p className="field__hint">
        {conteos.cuando ? `Contado el ${fechaHoraLima(conteos.cuando)} (hora de Lima). ` : ''}
        El panel cuenta con un día de margen; al borrar, el servidor decide qué venció de verdad. Cada lote de hasta 400 queda anotado en el Historial de acciones.
      </p>

      {destino && (
        <Modal
          title={`¿Borrar lo vencido de «${destino.titulo}»?`}
          size="sm"
          onClose={corriendo ? undefined : cerrar}
          footer={(
            <>
              <Button variant="secondary" onClick={cerrar} disabled={corriendo}>Cancelar</Button>
              <Button variant="danger" onClick={borrar} loading={corriendo}>
                {corriendo ? `Borrando… (${formatoCantidad(avance.borrados)})` : `Borrar ${formatoCantidad(cantidadDe(destino))}`}
              </Button>
            </>
          )}
        >
          <p className="modal-lead">{textoDeConfirmacion(tipoDe(destino.id), cantidadDe(destino))}</p>
          {corriendo && <p role="status" className="cell-muted">Se han borrado {formatoCantidad(avance.borrados)} en {avance.lotes} {avance.lotes === 1 ? 'lote' : 'lotes'}. No cierres esta página.</p>}
          {error && <p className="error-message" role="alert">{error}</p>}
        </Modal>
      )}
      <p className="sr-only" aria-live="polite">{corriendo ? `Borrando: ${avance.borrados} hasta ahora` : ''}</p>
    </div>
  );
};

export default Limpieza;
