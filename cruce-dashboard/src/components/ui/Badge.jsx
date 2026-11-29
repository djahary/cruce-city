const TONOS = ['success', 'error', 'warning', 'info', 'accent', 'neutral'];

/** Insignia de estado: punto de color + texto (el color solo no comunica). */
const Badge = ({ tone = 'neutral', children, className = '' }) => (
  <span className={`badge badge--${TONOS.includes(tone) ? tone : 'neutral'} ${className}`.trim()}>{children}</span>
);

export default Badge;
