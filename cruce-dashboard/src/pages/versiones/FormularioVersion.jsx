import { useRef, useState } from 'react';
import { FileUp, RotateCcw, Send, Wand2 } from 'lucide-react';
import { Badge, Button, Field } from '../../components/ui';
import { formatoTamano } from '../../version/codigo';
import { LIMITES } from '../../version/validacion';

// Orden de los campos para el resumen de errores y para el foco. `id` = id del control en el formulario.
const CAMPOS = [
  { campo: 'versionCode', id: 'version-codigo', etiqueta: 'Código de versión' },
  { campo: 'versionName', id: 'version-nombre', etiqueta: 'Nombre de la versión' },
  { campo: 'apkUrl', id: 'version-enlace', etiqueta: 'Enlace de descarga del APK' },
  { campo: 'sha256', id: 'version-huella', etiqueta: 'Huella SHA-256' },
  { campo: 'tamanoBytes', id: 'version-peso', etiqueta: 'Peso del archivo' },
  { campo: 'minimaVersionCode', id: 'version-minima', etiqueta: 'Obligatoria solo para versiones anteriores a' },
  { campo: 'notas', id: 'version-notas', etiqueta: 'Qué hay de nuevo' },
];

const fechaDeComprobacion = (iso) => {
  const ms = Date.parse(iso);
  return Number.isFinite(ms) ? new Intl.DateTimeFormat('es-PE', { timeZone: 'America/Lima', dateStyle: 'medium', timeStyle: 'short' }).format(ms) : iso;
};

/**
 * Formulario «Publicar una versión» (controlado: el estado vive en la pantalla para que la vista previa lo siga mientras se escribe).
 * Valida igual que las reglas (`validarFormulario`); los errores se muestran al salir del campo o al intentar publicar.
 */
const FormularioVersion = ({
  form, onCambio, validacion, intento, codigoSugerido, mismoCodigo, comprobadoEn,
  onCargarTexto, mensajeCarga, onRevisar, onDescartar, bloqueado,
}) => {
  const [tocados, setTocados] = useState({});
  const [pegado, setPegado] = useState('');
  const resumenRef = useRef(null);
  const { errores, avisos, datos } = validacion;

  const set = (campo) => (e) => onCambio({ ...form, [campo]: e.target.value });
  const tocar = (campo) => () => setTocados((t) => ({ ...t, [campo]: true }));
  const verError = (campo) => ((intento || tocados[campo]) && errores[campo]) || undefined;
  const hayErrores = Object.keys(errores).length > 0;

  const enviar = (e) => {
    e.preventDefault();
    onRevisar();
    if (hayErrores) setTimeout(() => resumenRef.current?.focus(), 0);
  };
  const irA = (id) => (e) => { e.preventDefault(); document.getElementById(id)?.focus(); };
  const leerArchivo = async (e) => {
    const archivo = e.target.files?.[0];
    if (!archivo) return;
    onCargarTexto(await archivo.text());
    e.target.value = '';
  };

  const largoHuella = datos.sha256.length;
  const pesoLegible = Number.isInteger(datos.tamanoBytes) && datos.tamanoBytes > 0 ? ` (${formatoTamano(datos.tamanoBytes)})` : '';
  const erroresVisibles = intento ? CAMPOS.filter((c) => errores[c.campo]) : [];

  return (
    <form className="card version-form" onSubmit={enviar} noValidate aria-labelledby="version-form-titulo">
      <h2 id="version-form-titulo" className="card__title">{mismoCodigo ? 'Corregir la versión actual' : 'Publicar una versión'}</h2>

      <details className="version-script" open>
        <summary>Cargar los datos del script (recomendado)</summary>
        <p className="field__hint">El script <code>publicar-version</code> prepara el archivo <code>datos-panel-….json</code> con todo lo de abajo: menos tecleo, menos errores.</p>
        <div className="field">
          <label htmlFor="version-archivo">Archivo datos-panel-….json</label>
          <input id="version-archivo" type="file" accept=".json,application/json" onChange={leerArchivo} />
        </div>
        <div className="field">
          <label htmlFor="version-pegar">…o pega su contenido</label>
          <textarea id="version-pegar" rows={3} value={pegado} onChange={(e) => setPegado(e.target.value)} spellCheck={false} />
        </div>
        <Button variant="secondary" icon={FileUp} onClick={() => { onCargarTexto(pegado); setPegado(''); }} disabled={!pegado.trim()}>Cargar lo pegado</Button>
        {mensajeCarga && <p className={mensajeCarga.error ? 'cell-error' : 'field__hint'} role={mensajeCarga.error ? 'alert' : 'status'}>{mensajeCarga.texto}</p>}
        {comprobadoEn && <p className="cell-inline"><Badge tone="success">Comprobado</Badge> El script comprobó la descarga el {fechaDeComprobacion(comprobadoEn)}</p>}
      </details>

      {erroresVisibles.length > 0 && (
        <div ref={resumenRef} className="error-message" role="alert" tabIndex={-1}>
          <p>Revisa estos {erroresVisibles.length} campo(s) antes de publicar:</p>
          <ul>
            {erroresVisibles.map((c) => <li key={c.campo}><a href={`#${c.id}`} onClick={irA(c.id)}>{c.etiqueta}</a>: {errores[c.campo]}</li>)}
          </ul>
        </div>
      )}

      <Field label="Código de versión" error={verError('versionCode')} hint={mismoCodigo ? 'Estás corrigiendo la versión publicada: el código no cambia.' : `Año, mes, día y número del día (AAMMDDNN). Debe ser mayor que el publicado.`}>
        <input id="version-codigo" type="text" inputMode="numeric" autoComplete="off" value={form.versionCode} onChange={set('versionCode')} onBlur={tocar('versionCode')} readOnly={mismoCodigo} />
      </Field>
      {!mismoCodigo && codigoSugerido && (
        <p className="version-sugerido">
          <Button variant="text" icon={Wand2} onClick={() => onCambio({ ...form, versionCode: String(codigoSugerido) })}>Usar el sugerido ({codigoSugerido})</Button>
        </p>
      )}

      <Field label="Nombre de la versión" error={verError('versionName')} hint="Lo que ve el vecino, por ejemplo 1.2.">
        <input id="version-nombre" type="text" autoComplete="off" value={form.versionName} onChange={set('versionName')} onBlur={tocar('versionName')} />
      </Field>

      <Field label="Enlace de descarga del APK" error={verError('apkUrl')} hint="El enlace directo del Release de GitHub (…/releases/download/…/cruce-N.apk).">
        <input id="version-enlace" type="text" inputMode="url" autoComplete="off" value={form.apkUrl} onChange={set('apkUrl')} onBlur={tocar('apkUrl')} />
      </Field>

      <Field label="Huella SHA-256 del archivo" error={verError('sha256')} hint={`${largoHuella} de ${LIMITES.sha256.largo}. Se aceptan mayúsculas y dos puntos: se corrigen solos.`}>
        <input id="version-huella" type="text" autoComplete="off" spellCheck={false} value={form.sha256} onChange={set('sha256')} onBlur={tocar('sha256')} />
      </Field>

      <Field label="Peso del archivo (bytes)" error={verError('tamanoBytes')} hint={`Lo que pesa el APK${pesoLegible}.`}>
        <input id="version-peso" type="text" inputMode="numeric" autoComplete="off" value={form.tamanoBytes} onChange={set('tamanoBytes')} onBlur={tocar('tamanoBytes')} />
      </Field>

      <fieldset className="fieldset version-tipo">
        <legend>¿Obligatoria?</legend>
        <div className="radio-row">
          <label className="radio-option"><input type="radio" name="version-tipo" value="opcional" checked={form.tipo === 'opcional'} onChange={set('tipo')} /> Opcional</label>
          <label className="radio-option"><input type="radio" name="version-tipo" value="obligatoria" checked={form.tipo === 'obligatoria'} onChange={set('tipo')} /> Obligatoria</label>
        </div>
        <p className="field__hint">
          {form.tipo === 'obligatoria'
            ? 'Los teléfonos con una versión anterior no podrán usar la app hasta actualizar. Antes de publicar verás las consecuencias.'
            : 'Los vecinos pueden dejarla para después. Conserva la obligación que ya esté publicada.'}
        </p>
      </fieldset>

      <details className="version-avanzadas" open={Boolean(form.minimaAvanzada) || Boolean(verError('minimaVersionCode'))}>
        <summary>Opciones avanzadas</summary>
        <Field label="Obligatoria solo para versiones anteriores a (código)" error={verError('minimaVersionCode')} hint="Déjalo vacío para usar la opción de arriba. Va de 0 hasta el código de esta versión.">
          <input id="version-minima" type="text" inputMode="numeric" autoComplete="off" value={form.minimaAvanzada} onChange={set('minimaAvanzada')} onBlur={tocar('minimaVersionCode')} />
        </Field>
      </details>

      <Field label="Qué hay de nuevo" error={verError('notas')} hint={`${[...form.notas].length} de ${LIMITES.notas.max}. Lo puede leer cualquiera: sin teléfonos ni correos.`}>
        <textarea id="version-notas" rows={4} value={form.notas} onChange={set('notas')} onBlur={tocar('notas')} />
      </Field>

      {avisos.length > 0 && (
        <ul className="note version-avisos" aria-label="Avisos">
          {avisos.map((a) => <li key={a}>{a}</li>)}
        </ul>
      )}

      <div className="form-actions form-actions--between">
        <Button variant="text" icon={RotateCcw} onClick={onDescartar}>Descartar cambios</Button>
        <Button type="submit" icon={Send} disabled={bloqueado}>Revisar y publicar</Button>
      </div>
    </form>
  );
};

export default FormularioVersion;
