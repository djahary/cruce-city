import { Eye, Inbox } from 'lucide-react';
import { Badge, Button, EmptyState, Table } from '../../components/ui';
import { fechaHoraLima } from '../../membresia/vigencia';
import { rolTexto, soles } from './formato';

/** Pagos con estado Pendiente (en vivo). Cada fila abre la constancia, desde donde se aprueba o se rechaza. */
const Pendientes = ({ pagos, onVer }) => {
  if (pagos.length === 0) {
    return (
      <div className="card">
        <EmptyState icon={Inbox} title="No hay pagos por aprobar" text="Cuando un vendedor o un chofer envíe la constancia de su pago, aparecerá aquí." />
      </div>
    );
  }
  return (
    <Table caption="Pagos de membresía pendientes de aprobar">
      <thead>
        <tr>
          <th scope="col">Vecino</th>
          <th scope="col">Rol</th>
          <th scope="col">Código</th>
          <th scope="col">Monto</th>
          <th scope="col">N.º de operación</th>
          <th scope="col">Enviado</th>
          <th scope="col">Constancia</th>
        </tr>
      </thead>
      <tbody>
        {pagos.map((p) => (
          <tr key={p.id}>
            <td className="cell-strong">{p.nombre || 'Vecino sin nombre'}</td>
            <td><Badge tone="accent">{rolTexto(p.rol)}</Badge></td>
            <td>{p.codigo}</td>
            <td>{soles(p.monto)}</td>
            <td>{p.operacion}</td>
            <td>{fechaHoraLima(p.creadoEn)}</td>
            <td>
              <Button variant="secondary" icon={Eye} onClick={() => onVer(p)} aria-label={`Ver constancia de ${p.nombre || 'este vecino'}`}>Ver constancia</Button>
            </td>
          </tr>
        ))}
      </tbody>
    </Table>
  );
};

export default Pendientes;
