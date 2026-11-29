import { useState } from 'react';
import { TriangleAlert } from 'lucide-react';
import { Button, Modal, Table } from '../../components/ui';
import { FRASE_DE_ALCANCE, avisoDeCorreccion, consecuenciasObligatoria, resumenDeCambios, subeLaObligacion } from '../../version/diferencias';

// Texto de cada acción: título del diálogo y nombre EXPLÍCITO del botón (nunca solo «Aceptar»).
const TEXTOS = {
  publicada: { titulo: (v) => `¿Publicar la versión ${v}?`, boton: 'Publicar' },
  obligatoria: { titulo: (v) => `¿Hacer obligatoria la versión ${v}?`, boton: 'Hacerla obligatoria' },
  obligacion_quitada: { titulo: (v) => `¿Quitar la obligación de la versión ${v}?`, boton: 'Quitar la obligación' },
  corregida: { titulo: (v) => `¿Guardar la corrección de la versión ${v}?`, boton: 'Guardar la corrección' },
};

/**
 * Confirmación de cualquier publicación: resumen de lo que cambia, el alcance («al abrir la app, hasta 24 horas después») y, si la
 * mínima sube, las consecuencias con una casilla de entendimiento y un botón de peligro. Se monta solo cuando está abierta.
 * `comprobado` = el script ya comprobó la descarga (si no, hay que confirmar a mano que el APK ya está subido y probado).
 */
const ConfirmarPublicacion = ({ publicado, nuevo, accion, comprobado, publicando, error, onCancelar, onConfirmar }) => {
  const [subido, setSubido] = useState(false);
  const [entendido, setEntendido] = useState(false);
  const fuerte = subeLaObligacion(publicado, nuevo);
  const pideSubido = accion !== 'obligacion_quitada' && !comprobado;
  const listo = (!pideSubido || subido) && (!fuerte || entendido);
  const texto = TEXTOS[accion] ?? TEXTOS.publicada;
  const botonFuerte = fuerte && accion === 'publicada' ? 'Publicar como obligatoria' : texto.boton;
  const avisoCorreccion = avisoDeCorreccion(publicado, nuevo);

  return (
    <Modal
      title={texto.titulo(nuevo.versionName)} size="lg" onClose={publicando ? undefined : onCancelar}
      footer={(
        <>
          <Button variant="secondary" onClick={onCancelar} disabled={publicando}>Cancelar</Button>
          <Button variant={fuerte ? 'danger' : 'primary'} onClick={onConfirmar} disabled={!listo} loading={publicando}>{publicando ? 'Publicando…' : botonFuerte}</Button>
        </>
      )}
    >
      <Table caption="Qué cambia respecto de lo publicado">
        <thead><tr><th scope="col">Dato</th><th scope="col">Ahora</th><th scope="col">Después</th></tr></thead>
        <tbody>
          {resumenDeCambios(publicado, nuevo).map((f) => (
            <tr key={f.campo} className={f.cambia ? undefined : 'cell-muted'}><th scope="row">{f.etiqueta}</th><td>{f.antes}</td><td>{f.despues}</td></tr>
          ))}
        </tbody>
      </Table>

      <p className="modal-lead">{FRASE_DE_ALCANCE}</p>
      {avisoCorreccion && <p className="error-message" role="alert">{avisoCorreccion}</p>}

      {fuerte && (
        <section className="card card--warning version-consecuencias" aria-labelledby="version-consecuencias-titulo">
          <h3 id="version-consecuencias-titulo" className="section-title section-title--warning"><TriangleAlert size={20} aria-hidden="true" /> Qué pasará si es obligatoria</h3>
          <ol>
            {consecuenciasObligatoria(nuevo.minimaVersionCode).map((c) => <li key={c}>{c}</li>)}
          </ol>
          <label className="radio-option version-casilla">
            <input type="checkbox" checked={entendido} onChange={(e) => setEntendido(e.target.checked)} />
            Entiendo que los vecinos con versiones anteriores quedarán bloqueados hasta que actualicen
          </label>
        </section>
      )}

      {pideSubido && (
        <label className="radio-option version-casilla">
          <input type="checkbox" checked={subido} onChange={(e) => setSubido(e.target.checked)} />
          Ya subí el APK a ese enlace y lo probé
        </label>
      )}
      {!pideSubido && accion !== 'obligacion_quitada' && <p className="cell-success">Comprobado por el script: el enlace descarga el archivo correcto.</p>}

      {error && <p className="error-message" role="alert">{error}</p>}
    </Modal>
  );
};

export default ConfirmarPublicacion;
