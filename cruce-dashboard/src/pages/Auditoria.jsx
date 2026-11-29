import { useCallback, useEffect, useRef, useState } from 'react';
import { RefreshCw, ScrollText } from 'lucide-react';
import { Badge, Button, EmptyState, PageHeader, Table } from '../components/ui';
import { auth } from '../firebase/config';
import { leerAuditoria, leerNombreDeAdmin, mensajeDeLectura } from '../auditoria/repositorio';
import { accionesPorGrupo, etiquetaDeAccion, grupoDeAccion } from '../auditoria/acciones';
import { administradoresDe, nombreDeAdmin, PAGINA_AUDITORIA, rutaEnLenguajeSimple } from '../auditoria/lectura';
import { fechaHoraLima } from '../version/codigo';

// Historial de acciones de los administradores (spec 030): lo que dejan las acciones sensibles del panel (la entrada `auditoria` va en la
// misma transacción que la acción). Solo lectura: no se edita ni se borra nada (las reglas tampoco lo permiten antes de los 2 años).

const CARGANDO = { estado: 'cargando', entradas: [], siguiente: null, cargandoMas: false, error: '' };

const Auditoria = () => {
  const [filtros, setFiltros] = useState({ admin: 'todos', accion: 'todas' });
  const [lista, setLista] = useState(CARGANDO);
  const [nombres, setNombres] = useState({}); // adminUid → nombre (una lectura por administrador, solo en memoria)
  const [admins, setAdmins] = useState([]); // administradores vistos, para el selector
  const peticion = useRef(0);
  const pedidos = useRef(new Set());

  const cargar = useCallback((f) => {
    const mia = ++peticion.current;
    leerAuditoria(f)
      .then(({ entradas, siguiente }) => {
        if (mia !== peticion.current) return;
        setLista({ estado: 'listo', entradas, siguiente, cargandoMas: false, error: '' });
        setAdmins((previos) => [...new Set([...previos, ...administradoresDe(entradas)])]);
      })
      .catch((error) => {
        console.error('Error leyendo el historial:', error);
        if (mia === peticion.current) setLista({ estado: 'error', entradas: [], siguiente: null, cargandoMas: false, error: mensajeDeLectura(error) });
      });
  }, []);

  useEffect(() => { cargar(filtros); }, [cargar, filtros]);

  // Nombre de cada administrador: se lee `users/{uid}` UNA vez por administrador y se guarda en memoria (decisión 0026: sin `adminNombre` en la entrada).
  useEffect(() => {
    const miUid = auth.currentUser?.uid;
    for (const uid of [...admins, ...(miUid ? [miUid] : [])]) {
      if (pedidos.current.has(uid)) continue;
      pedidos.current.add(uid);
      leerNombreDeAdmin(uid).then((n) => { if (n) setNombres((m) => ({ ...m, [uid]: n })); }).catch(() => {});
    }
  }, [admins]);

  const cambiarFiltros = (nuevo) => { setLista(CARGANDO); setFiltros(nuevo); };
  const actualizar = () => { setLista(CARGANDO); cargar(filtros); };
  const mas = () => {
    setLista((l) => ({ ...l, cargandoMas: true }));
    const mia = peticion.current;
    leerAuditoria(filtros, lista.siguiente)
      .then(({ entradas, siguiente }) => {
        if (mia !== peticion.current) return;
        setLista((l) => ({ estado: 'listo', entradas: [...l.entradas, ...entradas], siguiente, cargandoMas: false, error: '' }));
        setAdmins((previos) => [...new Set([...previos, ...administradoresDe(entradas)])]);
      })
      .catch((error) => {
        console.error('Error leyendo más historial:', error);
        if (mia === peticion.current) setLista((l) => ({ ...l, cargandoMas: false, estado: 'error', error: mensajeDeLectura(error) }));
      });
  };

  const miUid = auth.currentUser?.uid;
  const opcionesAdmin = [...new Set([...(miUid ? [miUid] : []), ...admins])];

  return (
    <div>
      <PageHeader
        title="Historial de acciones"
        subtitle="Lo que hacen los administradores con los datos de los vecinos. Solo se lee: no se puede editar ni borrar."
        actions={<Button variant="secondary" icon={RefreshCw} onClick={actualizar} loading={lista.estado === 'cargando'}>Actualizar</Button>}
      />

      <div className="reporte-filtros auditoria-filtros">
        <div className="field">
          <label htmlFor="auditoria-accion">Tipo de acción</label>
          <select id="auditoria-accion" value={filtros.accion} onChange={(e) => cambiarFiltros({ ...filtros, accion: e.target.value })}>
            <option value="todas">Todas las acciones</option>
            {accionesPorGrupo().map((g) => (
              <optgroup key={g.grupo} label={g.grupo}>
                {g.acciones.map((a) => <option key={a.codigo} value={a.codigo}>{a.etiqueta}</option>)}
              </optgroup>
            ))}
          </select>
        </div>
        <div className="field">
          <label htmlFor="auditoria-admin">Administrador</label>
          <select id="auditoria-admin" value={filtros.admin} onChange={(e) => cambiarFiltros({ ...filtros, admin: e.target.value })}>
            <option value="todos">Todos</option>
            {opcionesAdmin.map((uid) => <option key={uid} value={uid}>{uid === miUid ? `${nombreDeAdmin(uid, nombres)} (tú)` : nombreDeAdmin(uid, nombres)}</option>)}
          </select>
        </div>
      </div>

      {lista.estado === 'cargando' && <p className="cell-empty" role="status">Cargando el historial...</p>}
      {lista.estado === 'error' && <p className="cell-error" role="alert">{lista.error} <Button variant="text" onClick={actualizar}>Reintentar</Button></p>}
      {lista.estado === 'listo' && lista.entradas.length === 0 && (
        <EmptyState icon={ScrollText} title="Todavía no hay acciones registradas" text="Cada acción sensible de un administrador aparecerá aquí." />
      )}
      {lista.estado === 'listo' && lista.entradas.length > 0 && (
        <>
          <Table caption="Historial de acciones de los administradores">
            <thead>
              <tr><th scope="col">Fecha (Lima)</th><th scope="col">Acción</th><th scope="col">Administrador</th><th scope="col">Sobre qué</th><th scope="col">Resumen</th></tr>
            </thead>
            <tbody>
              {lista.entradas.map((e) => (
                <tr key={e.id}>
                  <td>{fechaHoraLima(e.en)}</td>
                  <td><span className="cell-strong">{etiquetaDeAccion(e.accion)}</span> <Badge tone="neutral">{grupoDeAccion(e.accion)}</Badge></td>
                  <td>{nombreDeAdmin(e.adminUid, nombres)}</td>
                  <td>{rutaEnLenguajeSimple(e.ruta)}</td>
                  <td className="reporte-resumen">{e.resumen || '—'}</td>
                </tr>
              ))}
            </tbody>
          </Table>
          {lista.siguiente !== null && lista.entradas.length >= PAGINA_AUDITORIA && (
            <div className="toolbar toolbar--start"><Button variant="secondary" onClick={mas} loading={lista.cargandoMas}>Cargar más</Button></div>
          )}
        </>
      )}
    </div>
  );
};

export default Auditoria;
