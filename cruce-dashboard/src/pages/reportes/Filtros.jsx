import { CATEGORIAS } from '../../reportes/categorias';
import { PESTANAS } from '../../reportes/filtros';
import { textoAccesibleDeContador, textoDeContador } from '../../reportes/contador';

/**
 * Pestañas de estado (Nuevos · Vistos · Resueltos · Todos) y selector de categoría. Cambiar un filtro reinicia la lista.
 * Solo «Nuevos» lleva número (el del contador del menú, que ya se tiene): contar los demás costaría lecturas.
 */
const Filtros = ({ filtros, onCambio, nuevos }) => (
  <>
    <div className="tabs-container" role="tablist" aria-label="Estado de los reportes">
      {PESTANAS.map((t) => {
        const numero = t.id === 'nuevo' ? textoDeContador(nuevos) : '';
        return (
          <button
            key={t.id}
            id={`reportes-tab-${t.id}`}
            type="button"
            role="tab"
            aria-selected={filtros.estado === t.id}
            aria-controls="reportes-panel"
            className={`tab-btn ${filtros.estado === t.id ? 'active' : ''}`}
            onClick={() => onCambio({ ...filtros, estado: t.id })}
          >
            {t.texto}{numero && <span aria-hidden="true"> ({numero})</span>}
            {numero && <span className="sr-only">, {textoAccesibleDeContador(nuevos)}</span>}
          </button>
        );
      })}
    </div>
    <div className="reporte-filtros">
      <div className="field">
        <label htmlFor="reportes-categoria">Categoría</label>
        <select id="reportes-categoria" value={filtros.categoria} onChange={(e) => onCambio({ ...filtros, categoria: e.target.value })}>
          <option value="todas">Todas las categorías</option>
          {CATEGORIAS.map((c) => <option key={c.codigo} value={c.codigo}>{c.etiqueta}</option>)}
        </select>
      </div>
    </div>
  </>
);

export default Filtros;
