// Tema de la interfaz: "sistema" (por defecto), "claro" u "oscuro". Se guarda en localStorage (solo comodidad
// del navegador; si no está disponible, el panel sigue funcionando con el tema del sistema).
const CLAVE = 'cruce_tema';
const ATRIBUTO = { claro: 'light', oscuro: 'dark' };

export const leerTema = () => {
  try {
    const t = localStorage.getItem(CLAVE);
    return t === 'claro' || t === 'oscuro' ? t : 'sistema';
  } catch {
    return 'sistema';
  }
};

export const aplicarTema = (tema) => {
  const raiz = document.documentElement;
  if (ATRIBUTO[tema]) raiz.setAttribute('data-theme', ATRIBUTO[tema]);
  else raiz.removeAttribute('data-theme');
};

export const guardarTema = (tema) => {
  try {
    if (tema === 'sistema') localStorage.removeItem(CLAVE);
    else localStorage.setItem(CLAVE, tema);
  } catch {
    // Sin almacenamiento: el cambio vale solo para esta sesión.
  }
  aplicarTema(tema);
};
