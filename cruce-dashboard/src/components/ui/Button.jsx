import { Loader2 } from 'lucide-react';

const CLASES = {
  primary: 'btn btn--primary',
  secondary: 'btn btn--secondary',
  text: 'btn btn--text',
  danger: 'btn btn--danger',
  success: 'btn btn--success',
  warning: 'btn btn--warning',
};

/**
 * Botón con texto siempre visible. Si solo lleva ícono, pasar `aria-label`.
 * variant: primary | secondary | text | danger | success | warning
 */
const Button = ({ variant = 'primary', icon: Icon, loading = false, disabled, className = '', children, type = 'button', ...rest }) => (
  <button
    type={type}
    className={`${CLASES[variant] || CLASES.primary} ${className}`.trim()}
    disabled={disabled || loading}
    aria-busy={loading || undefined}
    {...rest}
  >
    {loading ? <Loader2 size={18} className="spin" aria-hidden="true" /> : Icon && <Icon size={18} aria-hidden="true" />}
    {children}
  </button>
);

export default Button;
