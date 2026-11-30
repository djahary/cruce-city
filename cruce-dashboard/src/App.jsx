import React, { useState, useEffect, lazy, Suspense } from 'react';
import { BrowserRouter, Routes, Route, Navigate } from 'react-router-dom';
import { Toaster } from 'react-hot-toast';
import Login from './pages/Login';
// Cada pantalla se descarga solo cuando se abre (spec 007, B10).
const Dashboard = lazy(() => import('./pages/Dashboard'));
const Noticias = lazy(() => import('./pages/Noticias'));
const Directorio = lazy(() => import('./pages/Directorio'));
const Carteles = lazy(() => import('./pages/Carteles'));
const Obras = lazy(() => import('./pages/Obras'));
const Tienda = lazy(() => import('./pages/Tienda'));
const ITaxi = lazy(() => import('./pages/ITaxi'));
const Usuarios = lazy(() => import('./pages/Usuarios'));
const Membresias = lazy(() => import('./pages/Membresias'));
const Versiones = lazy(() => import('./pages/Versiones'));
const ReportesApp = lazy(() => import('./pages/ReportesApp'));
const Auditoria = lazy(() => import('./pages/Auditoria'));
const Bajas = lazy(() => import('./pages/Bajas'));
const Limpieza = lazy(() => import('./pages/Limpieza'));
const Comunidad = lazy(() => import('./pages/Comunidad'));
const Configuracion = lazy(() => import('./pages/Configuracion'));
import AdminLayout from './layouts/AdminLayout';
import { onAuthStateChanged, signOut } from 'firebase/auth';
import { auth } from './firebase/config';

function App() {
  const [isAuthenticated, setIsAuthenticated] = useState(false);
  const [isAdmin, setIsAdmin] = useState(false);
  const [loading, setLoading] = useState(true);

  // La sesión la mantiene Firebase Auth. Solo se abre el panel si el usuario
  // tiene el custom claim `admin: true`; cualquier otra cuenta se cierra.
  useEffect(() => {
    const unsubscribe = onAuthStateChanged(auth, async (user) => {
      if (!user) {
        setIsAuthenticated(false);
        setIsAdmin(false);
        setLoading(false);
        return;
      }
      try {
        const token = await user.getIdTokenResult(true);
        if (token.claims.admin === true) {
          setIsAuthenticated(true);
          setIsAdmin(true);
        } else {
          await signOut(auth);
          setIsAuthenticated(false);
          setIsAdmin(false);
        }
      } catch {
        // Sin conexión o token inválido: no se abre el panel.
        setIsAuthenticated(false);
        setIsAdmin(false);
      } finally {
        setLoading(false);
      }
    });
    return unsubscribe;
  }, []);

  if (loading) return <div>Cargando...</div>;

  return (
    <>
      <Toaster position="top-right" />
      <BrowserRouter>
        <Suspense fallback={<p className="cell-empty" role="status">Cargando...</p>}>
        <Routes>
          <Route path="/login" element={
            !isAuthenticated ? <Login /> : <Navigate to="/" />
          } />
          
          <Route path="/" element={
            isAuthenticated && isAdmin ? <AdminLayout setIsAuthenticated={setIsAuthenticated} /> : <Navigate to="/login" />
          }>
            <Route index element={<Dashboard />} />
            <Route path="noticias" element={<Noticias />} />
            <Route path="directorio" element={<Directorio />} />
            <Route path="carteles" element={<Carteles />} />
            <Route path="obras" element={<Obras />} />
            <Route path="tienda" element={<Tienda />} />
            <Route path="itaxi" element={<ITaxi />} />
            <Route path="usuarios" element={<Usuarios />} />
            <Route path="membresias" element={<Membresias />} />
            <Route path="comunidad" element={<Comunidad />} />
            <Route path="versiones" element={<Versiones />} />
            <Route path="reportes-app" element={<ReportesApp />} />
            <Route path="auditoria" element={<Auditoria />} />
            <Route path="bajas" element={<Bajas />} />
            <Route path="limpieza" element={<Limpieza />} />
            <Route path="configuracion" element={<Configuracion />} />
            <Route path="*" element={<Navigate to="/" replace />} />
          </Route>
        </Routes>
        </Suspense>
      </BrowserRouter>
    </>
  );
}

export default App;