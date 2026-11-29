import { Link } from 'react-router-dom';
import { ArrowRight } from 'lucide-react';

/**
 * Tile del lenguaje Bento Grid (spec 016). Una idea por tile: ícono + título corto + un dato o una acción.
 *
 * variant: accion | dato | media | lista | destacado | calido
 * size:    s (3 columnas) · w (6) · t (3 columnas, 2 filas) · l (6 columnas, 2 filas)
 *          o bien `span` = 3 | 4 | 6 | 12 y `rows` = 1 | 2 para control fino.
 * Interacción: con `to` es un enlace, con `onClick` un botón; en ambos casos todo el tile es tocable.
 * `heading` = etiqueta del título (h2 por defecto, tras el h1 de la página).
 * `label` = nombre accesible de la acción ("Publicar una noticia"). Nunca altura fija: solo `min-height`.
 * Texto sobre imagen (`media`) siempre con velo (--cruce-scrim).
 */
const TAMANOS = { s: [3, 1], w: [6, 1], t: [3, 2], l: [6, 2] };

const Tile = ({
  variant = 'accion', size = 's', span, rows, icon: Icon, title, value, text,
  to, onClick, label, image, children, footer, className = '', heading: Heading = 'h2',
}) => {
  const [colsBase, filasBase] = TAMANOS[size] || TAMANOS.s;
  const cols = span || colsBase;
  const filas = rows || filasBase;
  const clases = `tile tile--${variant} tile--c${cols}${filas === 2 ? ' tile--r2' : ''}${to || onClick ? ' tile--tocable' : ''} ${className}`.trim();
  const estilo = variant === 'media' && image ? { backgroundImage: `url("${image}")` } : undefined;

  const contenido = (
    <>
      {Icon && (
        <span className="tile__icon" aria-hidden="true">
          <Icon size={22} />
        </span>
      )}
      <div className="tile__body">
        {value !== undefined && value !== null && <p className="tile__value">{value}</p>}
        {title && <Heading className="tile__title">{title}</Heading>}
        {text && <p className="tile__text">{text}</p>}
        {children}
      </div>
      {(to || onClick) && variant !== 'dato' && <ArrowRight className="tile__arrow" size={18} aria-hidden="true" />}
      {footer}
    </>
  );

  if (to) return <Link to={to} className={clases} style={estilo} aria-label={label}>{contenido}</Link>;
  if (onClick) return <button type="button" className={clases} style={estilo} onClick={onClick} aria-label={label}>{contenido}</button>;
  return <div className={clases} style={estilo}>{contenido}</div>;
};

/** Cuadrícula bento de 12 columnas (6 en pantallas medianas, 2 en angostas). */
export const Bento = ({ children, className = '', ...rest }) => (
  <div className={`bento ${className}`.trim()} {...rest}>{children}</div>
);

/** Fila de un `Tile variant="lista"`: título + dato secundario opcional. */
export const TileItem = ({ children, meta }) => (
  <li className="tile__item">
    <span className="tile__item-text">{children}</span>
    {meta !== undefined && <span className="tile__item-meta">{meta}</span>}
  </li>
);

/** Enlace "Ver todo" al pie de un tile de lista. */
export const TileMore = ({ to, children = 'Ver todo' }) => (
  <Link to={to} className="tile__more">
    {children}
    <ArrowRight size={16} aria-hidden="true" />
  </Link>
);

export default Tile;
