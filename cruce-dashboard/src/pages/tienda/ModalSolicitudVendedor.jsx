import { useState } from 'react';
import { Check, X } from 'lucide-react';
import { Button, Modal } from '../../components/ui';
import { motivoSinAprobar } from '../../privado/direccion';
import { useDireccion } from '../solicitudes/useDireccion';
import DireccionSolicitud from '../solicitudes/DireccionSolicitud';

/**
 * Detalle de una solicitud de vendedor. Spec 027: se lee su dirección privada (la del negocio) y «Aprobar» queda deshabilitado
 * hasta marcar «Dirección verificada en persona» (y si falta la dirección, no se puede aprobar; sí rechazar).
 * Se monta una vez por solicitud abierta.
 */
const ModalSolicitudVendedor = ({ solicitud, onClose, onRechazar, onAprobar }) => {
  const direccion = useDireccion('vendedor', solicitud.id);
  const [verificada, setVerificada] = useState(false);
  const motivo = motivoSinAprobar({ fase: direccion.fase, direccion: direccion.direccion, verificada });
  const puedeAprobar = motivo === '';

  return (
    <Modal
      title="Detalle de la solicitud"
      onClose={onClose}
      footer={
        <>
          <Button variant="danger" icon={X} onClick={() => onRechazar(solicitud)}>Rechazar</Button>
          <Button variant="success" icon={Check} onClick={() => onAprobar(solicitud)} disabled={!puedeAprobar} aria-describedby={puedeAprobar ? undefined : 'aprobar-motivo'}>Aprobar</Button>
        </>
      }
    >
      <div className="data-grid">
        <div className="data-item full-width"><span>Negocio</span><p>{solicitud.nombreNegocio}</p></div>
        <div className="data-item full-width"><span>Descripción</span><p>{solicitud.descripcion || 'Sin descripción'}</p></div>
        <div className="data-item"><span>DNI</span><p>{solicitud.dni}</p></div>
        <div className="data-item"><span>Contacto</span><p>{solicitud.contacto}</p></div>
        <div className="data-item"><span>Tipo</span><p>{solicitud.tipo}</p></div>
        {solicitud.fotoNegocio && (
          <div className="data-item full-width">
            <span>Foto del negocio</span>
            <img
              src={solicitud.fotoNegocio.startsWith('data:') ? solicitud.fotoNegocio : `data:image/jpeg;base64,${solicitud.fotoNegocio}`}
              alt="Foto del negocio"
              className="preview-img preview-img--contain"
            />
          </div>
        )}
      </div>
      <DireccionSolicitud estado={direccion} verificada={verificada} onVerificada={setVerificada} />
      {!puedeAprobar && <p id="aprobar-motivo" className="note" role="status">Para aprobar: {motivo}</p>}
    </Modal>
  );
};

export default ModalSolicitudVendedor;
