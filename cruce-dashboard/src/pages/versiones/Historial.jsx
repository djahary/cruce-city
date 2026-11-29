import { Copy } from 'lucide-react';
import toast from 'react-hot-toast';
import { Badge, Button, EmptyState, Table } from '../../components/ui';
import { fechaHoraLima, formatoTamano } from '../../version/codigo';
import { describirTipo, etiquetaDeAccion, tipoDe } from '../../version/diferencias';

const copiar = async (texto) => {
  try { await navigator.clipboard.writeText(texto); toast.success('Huella copiada'); } catch { toast.error('No se pudo copiar. Selecciónala a mano.'); }
};

const Notas = ({ texto }) => {
  const t = texto.trim();
  if (!t) return <span className="cell-muted">—</span>;
  if (t.length <= 60) return <span className="version-notas-celda">{t}</span>;
  return <details className="version-notas-celda"><summary>{t.slice(0, 60)}…</summary>{t}</details>;
};

/**
 * Historial de lo publicado (`versiones_publicadas`: solo se añade), la entrada más reciente arriba, de 20 en 20.
 * `estado`: 'cargando' | 'listo' | 'error'.
 */
const Historial = ({ estado, entradas, hayMas, cargandoMas, onMas, onReintentar }) => (
  <section className="page-section" aria-labelledby="version-historial-titulo">
    <h2 id="version-historial-titulo" className="section-title">Historial de lo publicado</h2>
    <p className="field__hint">Cada publicación o cambio queda anotado aquí y no se puede borrar. Android no baja de versión: si una versión sale mala, publica una nueva con un código mayor.</p>

    {estado === 'cargando' && <p className="cell-empty" role="status">Cargando el historial...</p>}
    {estado === 'error' && (
      <p className="cell-error" role="alert">No se pudo leer el historial. <Button variant="text" onClick={onReintentar}>Reintentar</Button></p>
    )}
    {estado === 'listo' && entradas.length === 0 && <EmptyState title="Todavía no hay nada en el historial" text="Cuando publiques una versión aparecerá aquí." />}
    {estado === 'listo' && entradas.length > 0 && (
      <>
        <Table caption="Historial de versiones publicadas">
          <thead>
            <tr>
              <th scope="col">Fecha (Lima)</th><th scope="col">Versión</th><th scope="col">Tipo</th><th scope="col">Acción</th>
              <th scope="col">Peso</th><th scope="col">Notas</th><th scope="col">Huella</th>
            </tr>
          </thead>
          <tbody>
            {entradas.map((e) => (
              <tr key={e.id}>
                <td>{fechaHoraLima(e.publicadaEn)}</td>
                <td><span className="cell-strong">{e.versionName}</span> <span className="cell-muted">({e.versionCode})</span></td>
                <td><Badge tone={tipoDe(e) === 'obligatoria' ? 'warning' : 'neutral'}>{tipoDe(e) === 'obligatoria' ? 'Obligatoria' : 'Opcional'}</Badge>{tipoDe(e) === 'obligatoria' && <span className="sr-only"> {describirTipo(e)}</span>}</td>
                <td>{etiquetaDeAccion(e.accion)}</td>
                <td>{formatoTamano(e.tamanoBytes)}</td>
                <td><Notas texto={e.notas} /></td>
                <td>
                  <span className="code-chip">{e.sha256.slice(0, 12)}</span>
                  <Button variant="text" icon={Copy} onClick={() => copiar(e.sha256)} aria-label={`Copiar la huella completa de la versión ${e.versionName}`}>Copiar</Button>
                </td>
              </tr>
            ))}
          </tbody>
        </Table>
        {hayMas && <div className="toolbar toolbar--start"><Button variant="secondary" onClick={onMas} loading={cargandoMas}>Cargar más</Button></div>}
      </>
    )}
  </section>
);

export default Historial;
