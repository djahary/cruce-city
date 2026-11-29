import { Inbox } from 'lucide-react';
import { Badge, Button, EmptyState, Table } from '../../components/ui';
import { fechaHoraLima } from '../../version/codigo';
import { etiquetaDeCategoria } from '../../reportes/categorias';
import { etiquetaDeEstado, tonoDeEstado } from '../../reportes/estados';
import { nombreDeAndroid } from '../../reportes/android';
import { nombreParaAbrir, resumenDe } from '../../reportes/lectura';
import { mensajeVacio } from '../../reportes/filtros';

/**
 * Tabla de la bandeja, de 20 en 20. Los reportes nuevos van en negrita Y con la insignia «Nuevo» (el color solo no comunica).
 * `estado`: 'cargando' | 'listo' | 'error'. El listado no baja capturas (van aparte, en el detalle).
 */
const ListaReportes = ({ estado, reportes, filtros, hayMas, cargandoMas, error, onAbrir, onMas, onReintentar }) => {
  if (estado === 'cargando') return <p className="cell-empty" role="status">Cargando reportes...</p>;
  if (estado === 'error') {
    return <p className="cell-error" role="alert">{error || 'No se pudieron leer los reportes.'} <Button variant="text" onClick={onReintentar}>Reintentar</Button></p>;
  }
  if (reportes.length === 0) return <EmptyState icon={Inbox} title={mensajeVacio(filtros)} text="Cuando un vecino envíe un reporte desde la app aparecerá aquí." />;
  return (
    <>
      <Table caption="Reportes de problemas de la app">
        <thead>
          <tr>
            <th scope="col">Fecha (Lima)</th><th scope="col">Estado</th><th scope="col">Categoría</th><th scope="col">Vecino</th>
            <th scope="col">Qué pasó</th><th scope="col">App y teléfono</th><th scope="col"><span className="sr-only">Acciones</span></th>
          </tr>
        </thead>
        <tbody>
          {reportes.map((r) => (
            <tr key={r.id} className={r.estado === 'nuevo' ? 'reporte-nuevo' : undefined}>
              <td>{fechaHoraLima(r.creadoEn)}</td>
              <td><Badge tone={tonoDeEstado(r.estado)}>{etiquetaDeEstado(r.estado)}</Badge></td>
              <td>{etiquetaDeCategoria(r.categoria)}</td>
              <td>{r.nombre || '—'}</td>
              <td className="reporte-resumen">{resumenDe(r.descripcion)}</td>
              <td className="cell-muted">{[r.appVersionName, nombreDeAndroid(r.androidSdk), r.modelo].filter(Boolean).join(' · ')}</td>
              <td><Button variant="secondary" onClick={() => onAbrir(r)} aria-label={nombreParaAbrir(r)}>Abrir</Button></td>
            </tr>
          ))}
        </tbody>
      </Table>
      {hayMas && <div className="toolbar toolbar--start"><Button variant="secondary" onClick={onMas} loading={cargandoMas}>Cargar más</Button></div>}
    </>
  );
};

export default ListaReportes;
