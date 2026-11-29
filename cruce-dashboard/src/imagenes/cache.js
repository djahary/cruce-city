// Spec 022 · caché de imágenes del panel: SOLO en la memoria de la sesión (decisión 0026, punto 11: no se guarda nada en el disco).
// Clave `ruta#version`; con tope de entradas y descarte de la menos usada. Módulo PURO.

export const crearCache = (maximo = 200) => {
  const mapa = new Map();
  return {
    get(clave) {
      if (!mapa.has(clave)) return undefined;
      const valor = mapa.get(clave);
      mapa.delete(clave); // la usada pasa a ser la más reciente
      mapa.set(clave, valor);
      return valor;
    },
    set(clave, valor) {
      if (mapa.has(clave)) mapa.delete(clave);
      mapa.set(clave, valor);
      while (mapa.size > maximo) mapa.delete(mapa.keys().next().value);
    },
    has: (clave) => mapa.has(clave),
    get tamano() { return mapa.size; },
    vaciar() { mapa.clear(); },
  };
};

/** La caché que usa el panel durante una sesión. */
export const cacheDeSesion = crearCache(200);
