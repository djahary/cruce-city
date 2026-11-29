import { useEffect, useId, useRef } from 'react';
import { X } from 'lucide-react';

const FOCUSABLES = 'a[href], button:not([disabled]), input:not([disabled]), select:not([disabled]), textarea:not([disabled]), [tabindex]:not([tabindex="-1"])';

/**
 * Ventana modal accesible. Se monta solo cuando está abierta: {abierto && <Modal …>}.
 * Cierra con Esc o con clic en el fondo; devuelve el foco al elemento que la abrió; bloquea el scroll del fondo.
 */
const Modal = ({ title, onClose, footer, size = 'md', children }) => {
  const titleId = useId();
  const dialogRef = useRef(null);
  const cerrarRef = useRef(onClose);

  // Siempre la última función `onClose`, sin reiniciar el efecto (y el foco) en cada render del padre.
  useEffect(() => { cerrarRef.current = onClose; }, [onClose]);

  useEffect(() => {
    const previo = document.activeElement;
    const overflowPrevio = document.body.style.overflow;
    document.body.style.overflow = 'hidden';
    const dialog = dialogRef.current;
    (dialog?.querySelector('.modal-body input, .modal-body select, .modal-body textarea') || dialog?.querySelector(FOCUSABLES) || dialog)?.focus();

    const onKey = (e) => {
      if (e.key === 'Escape') {
        e.stopPropagation();
        cerrarRef.current?.();
      } else if (e.key === 'Tab' && dialog) {
        const items = [...dialog.querySelectorAll(FOCUSABLES)];
        if (items.length === 0) return;
        const primero = items[0];
        const ultimo = items[items.length - 1];
        if (e.shiftKey && document.activeElement === primero) { e.preventDefault(); ultimo.focus(); }
        else if (!e.shiftKey && document.activeElement === ultimo) { e.preventDefault(); primero.focus(); }
      }
    };
    document.addEventListener('keydown', onKey);
    return () => {
      document.removeEventListener('keydown', onKey);
      document.body.style.overflow = overflowPrevio;
      if (previo instanceof HTMLElement) previo.focus();
    };
  }, []);

  return (
    <div className="modal-overlay" onMouseDown={(e) => { if (e.target === e.currentTarget) onClose?.(); }}>
      <div ref={dialogRef} className={`modal-content modal--${size}`} role="dialog" aria-modal="true" aria-labelledby={titleId} tabIndex={-1}>
        <div className="modal-header">
          <h2 id={titleId}>{title}</h2>
          <button type="button" className="modal-close" onClick={onClose} aria-label="Cerrar ventana">
            <X size={22} aria-hidden="true" />
          </button>
        </div>
        <div className="modal-body">{children}</div>
        {footer && <div className="modal-footer">{footer}</div>}
      </div>
    </div>
  );
};

export default Modal;
