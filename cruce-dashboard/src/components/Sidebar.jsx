import { NavLink } from 'react-router-dom';
import {
  LayoutDashboard, Newspaper, Store, Users, Contact,
  MessageSquare, HardHat, GalleryVertical,
  Car, Settings, LogOut, ShieldAlert, Wallet, Smartphone, LifeBuoy, ScrollText, UserX, Eraser
} from 'lucide-react';
import toast from 'react-hot-toast';
import { signOut } from 'firebase/auth';
import { auth } from '../firebase/config';
import { useContadorNuevos } from '../reportes/useContadorNuevos';
import { reiniciar as reiniciarContador } from '../reportes/contadorStore';
import { textoAccesibleDeContador, textoDeContador } from '../reportes/contador';

// Menú agrupado, en lenguaje simple (spec 007). Los grupos de un solo ítem no llevan título.
const GRUPOS = [
  { titulo: null, items: [{ path: '/', icon: LayoutDashboard, label: 'Resumen' }] },
  {
    titulo: 'Contenido',
    items: [
      { path: '/noticias', icon: Newspaper, label: 'Noticias' },
      { path: '/obras', icon: HardHat, label: 'Obras' },
      { path: '/directorio', icon: Contact, label: 'Directorio' },
      { path: '/carteles', icon: GalleryVertical, label: 'Cartel de Inicio' },
    ],
  },
  {
    titulo: 'Comercio',
    items: [
      { path: '/tienda', icon: Store, label: 'Tienda' },
      { path: '/membresias', icon: Wallet, label: 'Membresías' },
    ],
  },
  {
    titulo: 'Comunidad',
    items: [
      { path: '/comunidad', icon: MessageSquare, label: 'Comunidad' },
      { path: '/usuarios', icon: Users, label: 'Vecinos' },
      { path: '/bajas', icon: UserX, label: 'Cuentas con baja atascada' },
    ],
  },
  { titulo: 'Transporte', items: [{ path: '/itaxi', icon: Car, label: 'iTaxi' }] },
  {
    titulo: 'Aplicación',
    items: [
      { path: '/versiones', icon: Smartphone, label: 'Versiones' },
      { path: '/reportes-app', icon: LifeBuoy, label: 'Reportes de la app', conContador: true },
      { path: '/auditoria', icon: ScrollText, label: 'Historial de acciones' },
      { path: '/limpieza', icon: Eraser, label: 'Limpieza de datos vencidos' },
    ],
  },
  { titulo: null, items: [{ path: '/configuracion', icon: Settings, label: 'Configuración' }] },
];

const Sidebar = ({ setIsAuthenticated, abierto = false, onNavigate }) => {
  const nuevos = useContadorNuevos();
  const handleLogout = async () => {
    await signOut(auth);
    reiniciarContador();
    setIsAuthenticated(false);
    toast.success("Sesión cerrada");
  };

  return (
    <aside id="menu-lateral" className={`sidebar ${abierto ? 'is-open' : ''}`}>
      <div className="sidebar-header">
        <ShieldAlert className="text-primary" size={28} aria-hidden="true" />
        <h2>Cruce Admin</h2>
      </div>

      <nav className="sidebar-nav" aria-label="Menú principal">
        {GRUPOS.map((grupo, i) => (
          <div key={grupo.titulo || grupo.items[0].label} className="nav-group" role="group" aria-labelledby={grupo.titulo ? `grupo-${i}` : undefined} aria-label={grupo.titulo ? undefined : grupo.items[0].label}>
            {grupo.titulo && <p id={`grupo-${i}`} className="nav-group__title">{grupo.titulo}</p>}
            {grupo.items.map((item) => (
              <NavLink
                key={item.path}
                to={item.path}
                end={item.path === '/'}
                onClick={onNavigate}
                className={({ isActive }) => `nav-item ${isActive ? 'active' : ''}`}
              >
                <item.icon size={20} aria-hidden="true" />
                <span>{item.label}</span>
                {item.conContador && textoDeContador(nuevos) && (
                  <>
                    <span className="nav-badge" aria-hidden="true">{textoDeContador(nuevos)}</span>
                    <span className="sr-only">, {textoAccesibleDeContador(nuevos)}</span>
                  </>
                )}
              </NavLink>
            ))}
          </div>
        ))}
      </nav>

      <div className="sidebar-footer">
        <button onClick={handleLogout} className="logout-btn">
          <LogOut size={20} aria-hidden="true" />
          <span>Cerrar sesión</span>
        </button>
      </div>
    </aside>
  );
};

export default Sidebar;
