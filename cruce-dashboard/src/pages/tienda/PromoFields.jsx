import { Field } from '../../components/ui';

/**
 * Campos comunes de los formularios "Crear banner" y "Editar banner" de la Tienda
 * (acción al tocar, destino, prioridad y vigencia). Solo presentación: el estado vive en Tienda.jsx.
 */
const PromoFields = ({
  edit = false, tiendas, productos,
  type, onTypeChange,
  targetId, onTargetChange,
  priority, onPriorityChange,
  duration, onDurationChange,
}) => (
  <>
    <Field label="Acción al tocar el banner">
      <select value={type} onChange={(e) => onTypeChange(e.target.value)}>
        <option value="ninguno">Ninguna (solo publicidad)</option>
        <option value="tienda">Abrir el perfil de una tienda</option>
        <option value="producto">Abrir el detalle de un producto</option>
      </select>
    </Field>

    {type === 'tienda' && (
      <Field label="Tienda de destino">
        <select
          value={targetId}
          onChange={(e) => {
            const t = tiendas.find((x) => x.id === e.target.value);
            onTargetChange(e.target.value, t ? (t.nombreNegocio || t.nombre) : '');
          }}
          required
        >
          <option value="">-- Elige una tienda --</option>
          {tiendas.map((t) => (
            <option key={t.id} value={t.id}>{t.nombreNegocio || t.nombre} ({t.nombre})</option>
          ))}
        </select>
      </Field>
    )}

    {type === 'producto' && (
      <Field label="Producto de destino">
        <select
          value={targetId}
          onChange={(e) => {
            const p = productos.find((x) => x.id === e.target.value);
            onTargetChange(e.target.value, p ? p.nombre : '');
          }}
          required
        >
          <option value="">-- Elige un producto --</option>
          {productos.map((p) => (
            <option key={p.id} value={p.id}>{p.nombre} - S/ {p.precio}</option>
          ))}
        </select>
      </Field>
    )}

    <div className="two-cols">
      <Field label="Prioridad (1 = primero)">
        <input type="number" min="1" value={priority} onChange={(e) => onPriorityChange(e.target.value)} required />
      </Field>
      <Field label={edit ? 'Extender vigencia' : 'Tiempo activo'}>
        <select value={duration} onChange={(e) => onDurationChange(e.target.value)}>
          {edit && <option value="keep">Mantener vigencia actual</option>}
          <option value="ilimitado">{edit ? 'Hacer ilimitado' : 'Ilimitado'}</option>
          <option value="1">1 día</option>
          <option value="7">7 días</option>
          <option value="15">15 días</option>
          <option value="30">30 días</option>
        </select>
      </Field>
    </div>
  </>
);

export default PromoFields;
