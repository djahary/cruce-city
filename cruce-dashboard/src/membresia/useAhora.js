import { useEffect, useState } from 'react';

/** Hora actual como estado: se renueva cada minuto para que «vence hoy» y los días restantes no se queden viejos. */
export const useAhora = (cadaMs = 60000) => {
  const [ahora, setAhora] = useState(() => Date.now());
  useEffect(() => {
    const t = setInterval(() => setAhora(Date.now()), cadaMs);
    return () => clearInterval(t);
  }, [cadaMs]);
  return ahora;
};
