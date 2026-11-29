/**
 * Tabla legible: contenedor con desplazamiento horizontal enfocable con teclado y nombre accesible.
 * `caption` se lee en pantalla de lectores (visible solo si `visibleCaption`).
 * Los <th> de la cabecera deben llevar scope="col".
 */
const Table = ({ caption, visibleCaption = false, children, className = '' }) => (
  <div className={`table-container ${className}`.trim()} role="region" aria-label={caption} tabIndex={0}>
    <table>
      {caption && <caption className={visibleCaption ? 'table__caption' : 'sr-only'}>{caption}</caption>}
      {children}
    </table>
  </div>
);

export default Table;
