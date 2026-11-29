import { initializeApp } from 'firebase/app';
import { getAuth, connectAuthEmulator } from 'firebase/auth';
import { getFirestore, connectFirestoreEmulator, disableNetwork, enableNetwork } from 'firebase/firestore';

// La configuración sale de variables de entorno (archivo `.env.local`, ignorado por git).
// Copia `.env.example` como `.env.local` y completa los valores.
const env = import.meta.env;
const firebaseConfig = {
  apiKey: env.VITE_FIREBASE_API_KEY,
  authDomain: env.VITE_FIREBASE_AUTH_DOMAIN,
  projectId: env.VITE_FIREBASE_PROJECT_ID,
  storageBucket: env.VITE_FIREBASE_STORAGE_BUCKET,
  messagingSenderId: env.VITE_FIREBASE_MESSAGING_SENDER_ID,
  appId: env.VITE_FIREBASE_APP_ID,
};

const nombres = {
  apiKey: 'VITE_FIREBASE_API_KEY',
  authDomain: 'VITE_FIREBASE_AUTH_DOMAIN',
  projectId: 'VITE_FIREBASE_PROJECT_ID',
  storageBucket: 'VITE_FIREBASE_STORAGE_BUCKET',
  messagingSenderId: 'VITE_FIREBASE_MESSAGING_SENDER_ID',
  appId: 'VITE_FIREBASE_APP_ID',
};

// Variables que faltan o siguen con el marcador de `.env.example`.
export const configFaltante = Object.keys(nombres)
  .filter((k) => !firebaseConfig[k] || String(firebaseConfig[k]).startsWith('tu-'))
  .map((k) => nombres[k]);

let auth = null;
let db = null;

if (configFaltante.length === 0) {
  const app = initializeApp(firebaseConfig);
  auth = getAuth(app);
  db = getFirestore(app);
  // Pruebas locales sin tocar producción: VITE_USE_EMULATORS=true (puertos de firebase.json por defecto;
  // se pueden cambiar con VITE_EMULATOR_AUTH_PORT / VITE_EMULATOR_FIRESTORE_PORT).
  if (env.VITE_USE_EMULATORS === 'true') {
    connectAuthEmulator(auth, `http://127.0.0.1:${env.VITE_EMULATOR_AUTH_PORT || 9199}`, { disableWarnings: true });
    connectFirestoreEmulator(db, '127.0.0.1', Number(env.VITE_EMULATOR_FIRESTORE_PORT || 8189));
    // El emulador habla HTTP/1.1 y Chrome permite solo 6 conexiones por host. Al recargar o abrir otra pantalla con URL completa,
    // Chrome guarda el documento anterior en su caché atrás/adelante (bfcache) con sus conexiones de Firestore abiertas; tras ~6
    // recargas seguidas ya no queda una libre y las escrituras nuevas quedan "pendientes". Cerramos la red de Firestore al ocultar
    // la página y la reabrimos si vuelve desde la caché. Solo en modo emulador; contra producción se espera que no haga falta (HTTPS multiplexado), pero no se ha medido.
    window.addEventListener('pagehide', () => { disableNetwork(db).catch(() => {}); });
    window.addEventListener('pageshow', (e) => { if (e.persisted) enableNetwork(db).catch(() => {}); });
  }
}

export { auth, db };
