import { useEffect, useRef } from 'react';
import { TriangleAlert } from 'lucide-react';
import { Button } from '../../components/ui';

/**
 * Confirmación de «Marcar como resuelto», DENTRO del detalle (sin apilar ventanas, que estorban al foco y al teclado).
 * Al resolver se borra la captura en la misma operación (decisión 0018 §3): el texto lo dice y el botón tiene nombre explícito.
 */
const ConfirmarResolver = ({ reporte, publicando, onCancelar, onConfirmar }) => {
  const titulo = useRef(null);
  const seccion = useRef(null);
  // El foco va al título (sin saltar) y se muestra TODA la confirmación, con sus botones.
  useEffect(() => { titulo.current?.focus({ preventScroll: true }); seccion.current?.scrollIntoView({ block: 'end' }); }, []);
  return (
    <section ref={seccion} className="card card--warning reporte-confirmar" role="group" aria-labelledby="reporte-confirmar-titulo">
      <h3 id="reporte-confirmar-titulo" ref={titulo} tabIndex={-1} className="section-title section-title--warning"><TriangleAlert size={20} aria-hidden="true" /> ¿Marcar como resuelto?</h3>
      <p>
        Un reporte resuelto <strong>ya no se puede volver a abrir ni cambiar</strong>.
        {reporte.tieneCaptura && <> Al resolverlo <strong>se borra su captura</strong> para liberar espacio; esto no se puede deshacer.</>}
      </p>
      <div className="form-actions">
        <Button variant="secondary" onClick={onCancelar} disabled={publicando}>Cancelar</Button>
        <Button variant="success" onClick={onConfirmar} loading={publicando}>{publicando ? 'Guardando…' : 'Marcar como resuelto'}</Button>
      </div>
    </section>
  );
};

export default ConfirmarResolver;
