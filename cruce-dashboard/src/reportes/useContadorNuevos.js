import { useEffect, useSyncExternalStore } from 'react';
import { contarSiHaceFalta, leerEstado, suscribir } from './contadorStore';

/** Número de reportes nuevos (o `null` si no se pudo contar). Cuenta al montarse y al volver a la pestaña si pasaron ≥ 5 minutos. */
export const useContadorNuevos = () => {
  const { n } = useSyncExternalStore(suscribir, leerEstado);
  useEffect(() => {
    contarSiHaceFalta();
    const alVolver = () => { if (document.visibilityState === 'visible') contarSiHaceFalta(); };
    document.addEventListener('visibilitychange', alVolver);
    return () => document.removeEventListener('visibilitychange', alVolver);
  }, []);
  return n;
};
