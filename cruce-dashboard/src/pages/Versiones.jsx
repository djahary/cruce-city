import { useCallback, useEffect, useMemo, useState } from 'react';
import { CalendarClock, CircleCheck, HardDrive, Pencil, RefreshCw, ShieldCheck, ShieldOff, Tag, TriangleAlert } from 'lucide-react';
import { Bento, Button, PageHeader, Tile } from '../components/ui';
import { PAGINA_HISTORIAL, leerHistorial, leerVersion, publicarVersion } from '../version/repositorio';
import { accionDe, describirTipo, tipoDe } from '../version/diferencias';
import { fechaHoraLima, formatoTamano, proponerCodigo } from '../version/codigo';
import { FORMULARIO_VACIO, cargarDatosDelScript, formDesdeDatos, validarFormulario } from '../version/formulario';
import { useAhora } from '../membresia/useAhora';
import FormularioVersion from './versiones/FormularioVersion';
import VistaPrevia from './versiones/VistaPrevia';
import ConfirmarPublicacion from './versiones/ConfirmarPublicacion';
import Historial from './versiones/Historial';

// Versiones de la app (spec 024): lo que se publica aquí lo ven los vecinos al abrir la app. Lee y escribe `appConfig/version`
// y anota cada cambio en `versiones_publicadas` (contrato: sdd/specs/024-actualizacion-propia/spec.md). Lógica pura con pruebas en src/version/.

/** Campos cuyo cambio invalida la comprobación del script (enlace, huella, peso y código identifican el archivo). */
const CAMPOS_COMPROBADOS = ['versionCode', 'apkUrl', 'sha256', 'tamanoBytes'];

const Versiones = () => {
  const ahora = useAhora();
  const [version, setVersion] = useState({ estado: 'cargando' });
  const [historial, setHistorial] = useState({ estado: 'cargando', entradas: [], siguiente: null, cargandoMas: false });
  const [form, setForm] = useState(FORMULARIO_VACIO);
  const [mismoCodigo, setMismoCodigo] = useState(false);
  const [claveFormulario, setClaveFormulario] = useState(0);
  const [intento, setIntento] = useState(false);
  const [comprobadoEn, setComprobadoEn] = useState(null);
  const [mensajeCarga, setMensajeCarga] = useState(null);
  const [revision, setRevision] = useState(null); // { datos, accion, comprobado }
  const [publicando, setPublicando] = useState(false);
  const [errorPublicar, setErrorPublicar] = useState('');
  const [exito, setExito] = useState(null);

  const cargarHistorial = useCallback(() => {
    leerHistorial()
      .then(({ entradas, siguiente }) => setHistorial({ estado: 'listo', entradas, siguiente, cargandoMas: false }))
      .catch((error) => { console.error('Error leyendo el historial de versiones:', error); setHistorial({ estado: 'error', entradas: [], siguiente: null, cargandoMas: false }); });
  }, []);
  const cargar = useCallback(() => {
    leerVersion()
      .then(setVersion)
      .catch((error) => { console.error('Error leyendo la versión publicada:', error); setVersion({ estado: 'error' }); });
    cargarHistorial();
  }, [cargarHistorial]);

  useEffect(() => { cargar(); }, [cargar]);

  const actualizar = () => { setVersion({ estado: 'cargando' }); setHistorial((h) => ({ ...h, estado: 'cargando' })); cargar(); };
  const masHistorial = () => {
    setHistorial((h) => ({ ...h, cargandoMas: true }));
    leerHistorial(historial.siguiente)
      .then(({ entradas, siguiente }) => setHistorial((h) => ({ estado: 'listo', entradas: [...h.entradas, ...entradas], siguiente, cargandoMas: false })))
      .catch((error) => { console.error('Error leyendo más historial:', error); setHistorial((h) => ({ ...h, cargandoMas: false, estado: 'error' })); });
  };

  const datos = version.estado === 'ok' ? version.datos : null;
  // Lo que había al abrir el formulario: la transacción de publicar lo compara con lo que hay AHORA en el servidor.
  const publicadoAntes = version.estado === 'ok' || version.estado === 'malformado' ? version.datos : null;
  const ultimaEntrada = historial.entradas[0] ?? null;
  const publicada = datos && ultimaEntrada && ultimaEntrada.versionCode === datos.versionCode ? ultimaEntrada.publicadaEn : 0;
  const puedeEscribir = version.estado === 'ok' || version.estado === 'vacio' || version.estado === 'malformado';

  const validacion = useMemo(() => validarFormulario(form, { publicado: datos, mismoCodigo }), [form, datos, mismoCodigo]);
  const sugerido = useMemo(() => { const r = proponerCodigo(datos?.versionCode ?? null, ahora); return r.ok ? r.codigo : null; }, [datos, ahora]);
  const obligatoriaEnVista = validacion.datos.minimaVersionCode > 0 && (form.tipo === 'obligatoria' || form.minimaAvanzada.trim() !== '');

  const reiniciarFormulario = () => {
    setForm(FORMULARIO_VACIO); setMismoCodigo(false); setIntento(false); setComprobadoEn(null); setMensajeCarga(null); setClaveFormulario((n) => n + 1);
  };
  const cargarTexto = (texto) => {
    const r = cargarDatosDelScript(texto);
    if (!r.ok) { setMensajeCarga({ error: true, texto: r.error }); return; }
    setForm(r.form);
    setMismoCodigo(false);
    setComprobadoEn(r.comprobadoEn);
    setIntento(false);
    setClaveFormulario((n) => n + 1);
    const notas = [];
    if (r.faltan.length) notas.push(`Faltan: ${r.faltan.join(', ')}.`);
    if (r.descartados.length) notas.push(`Se descartó lo que no es del contrato: ${r.descartados.join(', ')}.`);
    setMensajeCarga({ error: false, texto: `Datos cargados. Revísalos antes de publicar. ${notas.join(' ')}`.trim() });
  };
  const cambiar = (nuevo) => {
    // El tipo (opcional/obligatoria) y las notas no cambian el archivo: no invalidan «Comprobado».
    if (CAMPOS_COMPROBADOS.some((c) => nuevo[c] !== form[c])) setComprobadoEn(null);
    setForm(nuevo);
    setMensajeCarga(null);
  };
  const revisar = () => {
    setIntento(true);
    if (validacion.ok) setRevision({ datos: validacion.datos, accion: accionDe(datos, validacion.datos), comprobado: Boolean(comprobadoEn) });
  };

  // Acciones sobre lo ya publicado: no pasan por el formulario, solo por la confirmación.
  const hacerObligatoria = () => { setErrorPublicar(''); setRevision({ datos: { ...datos, minimaVersionCode: datos.versionCode }, accion: 'obligatoria', comprobado: false }); };
  const quitarObligacion = () => { setErrorPublicar(''); setRevision({ datos: { ...datos, minimaVersionCode: 0 }, accion: 'obligacion_quitada', comprobado: true }); };
  const corregirActual = () => {
    setForm(formDesdeDatos(datos)); setMismoCodigo(true); setIntento(false); setComprobadoEn(null); setMensajeCarga(null); setClaveFormulario((n) => n + 1);
    document.getElementById('version-form-titulo')?.scrollIntoView({ block: 'start' });
  };

  const confirmar = async () => {
    setPublicando(true);
    setErrorPublicar('');
    try {
      await publicarVersion({ datos: revision.datos, accion: revision.accion, publicadoAntes });
      setExito({ nombre: revision.datos.versionName, accion: revision.accion });
      setRevision(null);
      reiniciarFormulario();
      cargar();
    } catch (error) {
      console.error('Error publicando la versión:', error);
      setErrorPublicar(error.message);
    } finally {
      setPublicando(false);
    }
  };
  const cancelarRevision = () => { if (!publicando) { setRevision(null); setErrorPublicar(''); } };

  return (
    <div>
      <PageHeader
        title="Versiones de la app"
        subtitle="Lo que publiques aquí lo verán los vecinos al abrir la app."
        actions={<Button variant="secondary" icon={RefreshCw} onClick={actualizar} loading={version.estado === 'cargando'}>Actualizar</Button>}
      />

      {exito && (
        <div className="note version-exito" role="status">
          <p><CircleCheck size={18} aria-hidden="true" /> <strong>Ya está publicada la versión {exito.nombre}.</strong> Los teléfonos la verán al abrir la app (hasta 24 horas después).</p>
          <p>Recuerda actualizar la página de descarga: copia <code>version.json</code> (lo deja el script <code>publicar-version</code>) a <code>docs/</code> y publica la página.</p>
          <Button variant="secondary" onClick={() => setExito(null)}>Entendido</Button>
        </div>
      )}

      {version.estado === 'cargando' && <p className="cell-empty" role="status">Cargando la versión publicada...</p>}

      {version.estado === 'error' && (
        <p className="cell-error" role="alert">
          No se pudo leer la versión publicada. Revisa tu conexión.{' '}
          <Button variant="text" onClick={actualizar}>Reintentar</Button>
        </p>
      )}

      {version.estado === 'vacio' && (
        <p className="note" role="status">Todavía no hay una versión publicada: la app no ofrece ni exige nada.</p>
      )}

      {version.estado === 'malformado' && (
        <section className="card card--warning page-section" aria-labelledby="version-malformada">
          <h2 id="version-malformada" className="section-title section-title--warning"><TriangleAlert size={20} aria-hidden="true" /> La versión publicada no tiene el formato correcto</h2>
          <p className="modal-lead">La app la ignora: no ofrece ni exige nada. Puedes corregirlo publicando una versión nueva. Esto es lo que falla:</p>
          <ul className="constancia__avisos">
            {Object.values(version.errores).map((mensaje) => <li key={mensaje}>{mensaje}</li>)}
          </ul>
        </section>
      )}

      {datos && (
        <section aria-labelledby="version-publicada">
          <h2 id="version-publicada" className="section-title">Lo publicado ahora</h2>
          <Bento>
            <Tile variant="dato" size="s" icon={Tag} title="Versión" value={datos.versionName} text={`Código ${datos.versionCode}`} />
            <Tile variant="dato" size="s" icon={HardDrive} title="Peso" value={formatoTamano(datos.tamanoBytes)} text="Lo que pesa la descarga" />
            <Tile
              variant="dato" size="s" icon={ShieldCheck} title="Tipo"
              value={tipoDe(datos) === 'obligatoria' ? 'Obligatoria' : 'Opcional'}
              text={tipoDe(datos) === 'obligatoria' ? describirTipo(datos).replace('Obligatoria ', '') : 'Los vecinos pueden dejarla para después'}
            />
            <Tile variant="dato" size="s" icon={CalendarClock} title="Publicada" value={publicada ? fechaHoraLima(publicada) : '—'} text={publicada ? 'Hora de Lima' : 'Sin fecha en el historial'} />
          </Bento>
          <div className="row-actions version-acciones">
            {tipoDe(datos) === 'opcional'
              ? <Button variant="warning" icon={ShieldCheck} onClick={hacerObligatoria}>Hacerla obligatoria</Button>
              : <Button variant="secondary" icon={ShieldOff} onClick={quitarObligacion}>Quitar la obligación</Button>}
            <Button variant="secondary" icon={Pencil} onClick={corregirActual}>Corregir la versión actual</Button>
          </div>
          <p className="field__hint">
            Para deshacer una versión mala publica una nueva con un código mayor: Android no baja de versión. El aviso no se puede borrar desde aquí; para
            dejar de exigir una actualización usa «Quitar la obligación».
          </p>
        </section>
      )}

      {puedeEscribir && (
        <div className="version-layout">
          <FormularioVersion
            key={claveFormulario}
            form={form} onCambio={cambiar} validacion={validacion} intento={intento}
            codigoSugerido={sugerido} mismoCodigo={mismoCodigo} comprobadoEn={comprobadoEn}
            onCargarTexto={cargarTexto} mensajeCarga={mensajeCarga}
            onRevisar={revisar} onDescartar={reiniciarFormulario}
          />
          <section className="version-preview" aria-labelledby="version-vista-titulo">
            <h2 id="version-vista-titulo" className="card__title">Así lo verá el vecino</h2>
            <p className="field__hint">Es una aproximación: la pantalla real de la app puede variar un poco.</p>
            <VistaPrevia
              nombre={validacion.datos.versionName} tamanoBytes={validacion.datos.tamanoBytes} notas={validacion.datos.notas} obligatoria={obligatoriaEnVista}
            />
          </section>
        </div>
      )}

      <Historial
        estado={historial.estado} entradas={historial.entradas} hayMas={historial.siguiente !== null && historial.entradas.length >= PAGINA_HISTORIAL}
        cargandoMas={historial.cargandoMas} onMas={masHistorial} onReintentar={cargarHistorial}
      />

      {revision && (
        <ConfirmarPublicacion
          key={`${revision.accion}-${revision.datos.versionCode}-${revision.datos.minimaVersionCode}`}
          publicado={datos} nuevo={revision.datos} accion={revision.accion} comprobado={revision.comprobado}
          publicando={publicando} error={errorPublicar} onCancelar={cancelarRevision} onConfirmar={confirmar}
        />
      )}
    </div>
  );
};

export default Versiones;
