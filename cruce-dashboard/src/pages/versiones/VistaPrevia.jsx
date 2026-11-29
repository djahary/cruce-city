import { useMemo } from 'react';
import { formatoTamano } from '../../version/codigo';
import { formatearTexto, leerStringsAndroid, textosVistaPrevia } from '../../version/textos';
// Los textos REALES viven en Android (strings.xml, prefijo `actualizacion_`, solo lectura desde aquí): la maqueta no los repite.
import stringsAndroid from '../../../../app/src/main/res/values/strings.xml?raw';

const TEXTOS = textosVistaPrevia(leerStringsAndroid(stringsAndroid));

/**
 * Así lo verá el vecino: la hoja de actualización de Android reproducida con los tokens del panel. Solo es una aproximación.
 * Los «botones» son maquetas (no se pueden enfocar); la región lleva un texto equivalente para lectores de pantalla.
 * Las notas se muestran como TEXTO (nunca HTML).
 */
const VistaPrevia = ({ nombre, tamanoBytes, notas, obligatoria }) => {
  const t = TEXTOS.textos;
  const nombreTxt = nombre || '—';
  const pesoTxt = Number.isInteger(tamanoBytes) && tamanoBytes > 0 ? formatoTamano(tamanoBytes) : '— MB';
  const notasTxt = notas && notas.trim() ? notas.trim() : 'Las notas aparecerán aquí.';
  const titulo = obligatoria ? t.tituloObligatoria : t.tituloOpcional;
  const versionLinea = useMemo(() => (t.versionYPeso ? formatearTexto(t.versionYPeso, nombreTxt, pesoTxt) : ''), [t.versionYPeso, nombreTxt, pesoTxt]);
  const botones = obligatoria ? [t.botonActualizar, t.botonComoInstalar, t.botonCerrarSesion] : [t.botonActualizar, t.botonMasTarde];

  if (TEXTOS.faltan.length > 0) {
    return <p className="note" role="status">No pude leer los textos de la app de Android ({TEXTOS.faltan.join(', ')}); la vista previa no se puede mostrar.</p>;
  }

  const equivalente = `Pantalla con el título «${titulo}», la línea «${versionLinea}», las notas «${notasTxt}»${obligatoria ? `, el aviso «${t.avisoObligatoria}»` : ''} y los botones ${botones.map((x) => `«${x}»`).join(', ')}.`;

  return (
    <div role="group" aria-label="Vista previa de lo que verá el vecino" className="version-phone">
      <div aria-hidden="true" className="version-sheet">
        <p className="version-sheet__title">{titulo}</p>
        <p className="version-sheet__version">{versionLinea}</p>
        <p className="version-sheet__notes">{notasTxt}</p>
        {obligatoria && <p className="version-sheet__warning">{t.avisoObligatoria}</p>}
        <div className="version-sheet__buttons">
          {botones.map((x, i) => <span key={x} className={`version-mock-btn${i === 0 ? ' version-mock-btn--primary' : ''}`}>{x}</span>)}
        </div>
      </div>
      <p className="sr-only">{equivalente}</p>
    </div>
  );
};

export default VistaPrevia;
