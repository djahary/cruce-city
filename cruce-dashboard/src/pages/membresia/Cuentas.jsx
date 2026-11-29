import { CalendarPlus, CircleCheck } from 'lucide-react';
import { Badge, Button, EmptyState, Table } from '../../components/ui';
import { diasRestantes, libre } from '../../membresia/vigencia';
import { rolTexto } from './formato';

const cuandoVence = (fila, ahora, tipo) => {
  const d = diasRestantes(fila.efectivo, ahora);
  if (tipo === 'pronto') return d <= 0 ? 'Hoy' : d === 1 ? 'Mañana' : `En ${d} días`;
  if (!fila.venceX) return '—';
  const h = -diasRestantes(fila.venceX, ahora);
  return h <= 0 ? 'Hoy' : h === 1 ? 'Hace 1 día' : `Hace ${h} días`;
};

/**
 * «Vencen pronto» (≤ 7 días, incluye a quienes están en el mes gratis) y «Vencidas». Una fila por cuenta y rol:
 * quien tiene tienda y taxi sale dos veces porque son dos membresías independientes.
 */
const Cuentas = ({ tipo, filas, config, ahora, onAjustar }) => {
  const sinCobro = libre(config, ahora);
  const vacio = tipo === 'pronto'
    ? { icon: CircleCheck, title: 'Nadie vence pronto', text: 'Cuando el vencimiento de una cuenta esté a 7 días o menos, aparecerá aquí.' }
    : { icon: CircleCheck, title: 'No hay cuentas vencidas', text: sinCobro ? 'El cobro todavía no corre, así que nadie está vencido.' : 'Todas las cuentas con tienda o taxi están al día.' };

  return (
    <div>
      {sinCobro && (
        <p className="note" role="status">
          {config && config.habilitada ? 'El cobro todavía no empieza' : 'El cobro está apagado'}: nadie queda suspendido todavía.
        </p>
      )}
      {filas.length === 0 ? (
        <div className="card"><EmptyState icon={vacio.icon} title={vacio.title} text={vacio.text} /></div>
      ) : (
        <Table caption={tipo === 'pronto' ? 'Cuentas que vencen en los próximos 7 días' : 'Cuentas vencidas'}>
          <thead>
            <tr>
              <th scope="col">Vecino</th>
              <th scope="col">Rol</th>
              <th scope="col">Estado</th>
              <th scope="col">{tipo === 'pronto' ? 'Vence' : 'Venció'}</th>
              <th scope="col">Acción</th>
            </tr>
          </thead>
          <tbody>
            {filas.map((f) => (
              <tr key={`${f.uid}-${f.rol}`}>
                <td>
                  <p className="cell-strong">{f.nombre}</p>
                  {f.negocio && f.rol === 'tienda' && <p className="cell-muted">{f.negocio}</p>}
                </td>
                <td><Badge tone="accent">{rolTexto(f.rol)}</Badge></td>
                <td><Badge tone={f.estado.tono}>{f.estado.texto}</Badge></td>
                <td>{cuandoVence(f, ahora, tipo)}</td>
                <td>
                  <Button variant="secondary" icon={CalendarPlus} onClick={() => onAjustar(f)} aria-label={`Ajustar días de ${f.nombre} (${rolTexto(f.rol)})`}>Ajustar días</Button>
                </td>
              </tr>
            ))}
          </tbody>
        </Table>
      )}
    </div>
  );
};

export default Cuentas;
