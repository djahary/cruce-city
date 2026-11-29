import { Children, cloneElement, isValidElement, useId } from 'react';

/**
 * Campo de formulario: etiqueta enlazada (`htmlFor`), ayuda y error accesibles.
 * Uso: <Field label="Título" hint="Máx. 80 letras"><input value=… onChange=… /></Field>
 * Acepta un único <input>, <select> o <textarea> como hijo.
 */
const Field = ({ label, hint, error, children, className = '' }) => {
  const id = useId();
  const ayudaId = hint || error ? `${id}-ayuda` : undefined;
  const control = Children.only(children);
  const conAria = isValidElement(control)
    ? cloneElement(control, {
        id: control.props.id || id,
        'aria-describedby': ayudaId,
        'aria-invalid': error ? true : undefined,
      })
    : control;
  return (
    <div className={`field ${className}`.trim()}>
      <label htmlFor={isValidElement(control) ? control.props.id || id : undefined}>{label}</label>
      {conAria}
      {(hint || error) && (
        <p id={ayudaId} className={error ? 'field__error' : 'field__hint'}>
          {error || hint}
        </p>
      )}
    </div>
  );
};

export default Field;
