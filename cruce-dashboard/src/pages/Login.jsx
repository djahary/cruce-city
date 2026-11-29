import React, { useState } from 'react';
import { ShieldAlert, LogIn } from 'lucide-react';
import toast from 'react-hot-toast';
import { signInWithEmailAndPassword, signOut } from 'firebase/auth';
import { auth } from '../firebase/config';
import { aCorreo } from '../firebase/aCorreo';

// Mensajes en lenguaje simple para los errores de Firebase Auth.
const mensajeDeError = (code) => {
  switch (code) {
    case 'auth/invalid-credential':
    case 'auth/wrong-password':
    case 'auth/user-not-found':
    case 'auth/invalid-email':
      return 'DNI, correo o contraseña incorrectos.';
    case 'auth/too-many-requests':
      return 'Demasiados intentos. Espera unos minutos e inténtalo de nuevo.';
    case 'auth/network-request-failed':
      return 'No hay conexión a internet. Revisa tu red e inténtalo de nuevo.';
    case 'auth/user-disabled':
      return 'Esta cuenta está deshabilitada.';
    default:
      return 'No se pudo iniciar sesión. Inténtalo de nuevo.';
  }
};

// La sesión (y el permiso de administrador) la decide Firebase Auth:
// App.jsx escucha onAuthStateChanged y abre el panel solo si el usuario tiene el claim `admin`.
const Login = () => {
  const [usuario, setUsuario] = useState(''); // DNI de 8 dígitos o correo
  const [password, setPassword] = useState('');
  const [error, setError] = useState('');
  const [loading, setLoading] = useState(false);

  const handleLogin = async (e) => {
    e.preventDefault();
    setError('');

    const r = aCorreo(usuario);
    if (r.error) {
      setError(r.error);
      return;
    }

    setLoading(true);
    try {
      const cred = await signInWithEmailAndPassword(auth, r.correo, password);
      const token = await cred.user.getIdTokenResult(true);
      if (token.claims.admin !== true) {
        await signOut(auth);
        setError('Tu cuenta no tiene permiso de administrador.');
        toast.error('Sin permiso de administrador');
      } else {
        toast.success('Bienvenido al Panel de Control');
      }
    } catch (err) {
      setError(mensajeDeError(err && err.code));
      toast.error('No se pudo iniciar sesión');
    } finally {
      setLoading(false);
    }
  };

  return (
    <main className="login-container">
      <div className="login-card">
        <div className="login-header">
          <ShieldAlert size={48} className="text-primary" aria-hidden="true" />
          <h1>Cruce el Milagro</h1>
          <p style={{ color: 'var(--cruce-text-secondary)', fontSize: '0.9rem', marginTop: '4px' }}>Panel Administrativo</p>
        </div>

        {error && <div className="error-message" role="alert">{error}</div>}

        <form onSubmit={handleLogin}>
          <div className="form-group">
            <label htmlFor="login-usuario">DNI o correo electrónico</label>
            <input 
              id="login-usuario"
              type="text" 
              value={usuario}
              onChange={(e) => setUsuario(e.target.value)}
              placeholder="12345678 o tu-correo@ejemplo.com" 
              autoComplete="username"
              autoCapitalize="none"
              spellCheck={false}
              required 
            />
          </div>
          <div className="form-group">
            <label htmlFor="login-password">Contraseña</label>
            <input 
              id="login-password"
              type="password" 
              value={password}
              onChange={(e) => setPassword(e.target.value)}
              placeholder="••••••••" 
              autoComplete="current-password"
              required 
            />
          </div>
          <button type="submit" className="btn-primary" disabled={loading}>
            {loading ? 'Verificando...' : (
              <>
                <LogIn size={20} />
                Ingresar al Sistema
              </>
            )}
          </button>
        </form>
      </div>
    </main>
  );
};

export default Login;