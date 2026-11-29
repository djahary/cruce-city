// Spec 025 · nombre comercial de Android a partir de `Build.VERSION.SDK_INT` (`androidSdk`). Módulo PURO.
// El mismo cuadro lo debe usar el panel móvil (se lo dejó en la bitácora).

const NOMBRES = {
  21: '5.0', 22: '5.1', 23: '6', 24: '7.0', 25: '7.1', 26: '8.0', 27: '8.1', 28: '9', 29: '10', 30: '11',
  31: '12', 32: '12L', 33: '13', 34: '14', 35: '15', 36: '16',
};

/** «Android 14» para 34; un nivel que no está en el cuadro se muestra como «API n». */
export const nombreDeAndroid = (sdk) => {
  if (!Number.isInteger(sdk)) return 'Android desconocido';
  return NOMBRES[sdk] ? `Android ${NOMBRES[sdk]}` : `API ${sdk}`;
};

/** «Android 14 (API 34)», o solo «API 99» si no se conoce el nombre. */
export const androidCompleto = (sdk) => (Number.isInteger(sdk) && NOMBRES[sdk] ? `${nombreDeAndroid(sdk)} (API ${sdk})` : nombreDeAndroid(sdk));
