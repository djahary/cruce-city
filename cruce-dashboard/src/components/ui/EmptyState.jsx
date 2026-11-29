/** Estado vacío: ícono + mensaje amable + acción opcional. */
const EmptyState = ({ icon: Icon, title, text, action }) => (
  <div className="empty-state">
    {Icon && (
      <span className="empty-state__icon" aria-hidden="true">
        <Icon size={28} />
      </span>
    )}
    <p className="empty-state__title">{title}</p>
    {text && <p className="empty-state__text">{text}</p>}
    {action}
  </div>
);

export default EmptyState;
