/** Tarjeta de superficie con borde suave. `title` y `actions` son opcionales. */
const Card = ({ title, actions, as: Tag = 'section', className = '', children, ...rest }) => (
  <Tag className={`card ${className}`.trim()} {...rest}>
    {(title || actions) && (
      <div className="card__head">
        {title && <h2 className="card__title">{title}</h2>}
        {actions && <div className="card__actions">{actions}</div>}
      </div>
    )}
    {children}
  </Tag>
);

export default Card;
