import { useEffect, useRef, useState } from 'react';
import { Outlet } from 'react-router-dom';
import { Menu, X } from 'lucide-react';
import Sidebar from '../components/Sidebar';

// En pantallas angostas (< 900 px) el menú es un cajón: botón "Menú"; se cierra al elegir una página, con Esc o tocando el fondo.
const AdminLayout = ({ setIsAuthenticated }) => {
  const [menuAbierto, setMenuAbierto] = useState(false);
  const botonRef = useRef(null);
  const primeraVez = useRef(true);

  // Esc cierra; al abrir, el foco pasa al menú y al cerrar vuelve al botón.
  useEffect(() => {
    if (primeraVez.current) { primeraVez.current = false; return undefined; }
    if (menuAbierto) {
      document.querySelector('#menu-lateral a')?.focus();
      const onKey = (e) => { if (e.key === 'Escape') setMenuAbierto(false); };
      document.addEventListener('keydown', onKey);
      return () => document.removeEventListener('keydown', onKey);
    }
    botonRef.current?.focus();
    return undefined;
  }, [menuAbierto]);

  return (
    <div className="admin-layout">
      <header className="topbar">
        <button
          ref={botonRef}
          type="button"
          className="topbar__button"
          aria-expanded={menuAbierto}
          aria-controls="menu-lateral"
          onClick={() => setMenuAbierto((v) => !v)}
        >
          {menuAbierto ? <X size={22} aria-hidden="true" /> : <Menu size={22} aria-hidden="true" />}
          <span>{menuAbierto ? 'Cerrar menú' : 'Menú'}</span>
        </button>
        <span className="topbar__title">Cruce Admin</span>
      </header>

      {menuAbierto && <div className="drawer-backdrop" onClick={() => setMenuAbierto(false)} aria-hidden="true" />}
      <Sidebar setIsAuthenticated={setIsAuthenticated} abierto={menuAbierto} onNavigate={() => setMenuAbierto(false)} />
      <main className="main-content">
        <Outlet />
      </main>
    </div>
  );
};

export default AdminLayout;
