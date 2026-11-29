/** Encabezado de página: título (h1), subtítulo opcional y acciones a la derecha. */
const PageHeader = ({ title, subtitle, actions }) => (
  <header className="page-header">
    <div>
      <h1 className="page-title">{title}</h1>
      {subtitle && <p className="page-subtitle">{subtitle}</p>}
    </div>
    {actions && <div className="page-header__actions">{actions}</div>}
  </header>
);

export default PageHeader;
