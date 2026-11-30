import { useEffect, useMemo, useRef, useState } from 'react';
import { Plus, Edit2, Trash2, RefreshCw, GalleryVertical, ImagePlus } from 'lucide-react';
import toast from 'react-hot-toast';
import { Badge, Button, EmptyState, Field, Modal, PageHeader, Table } from '../components/ui';
import Miniatura from '../imagenes/Miniatura';
import { prepararImagenCartel } from '../imagenes/comprimir';
import { ATAJOS, MAX_ACTIVOS, TITULO_MAX, activosHoy, atajo, aMs, diasDeCartel, estadoDe, etiquetaDeEstado, fechaCorta, ordenarCarteles, validarCartel } from '../carteles/cartel';
import { actualizar, crear, eliminar, escuchar } from '../carteles/repositorio';

// Cartel de Inicio (decisión 0034): el cartel que sale casi a pantalla completa cuando el vecino abre la app.
// Se administra aquí: título, imagen vertical, días en que se muestra y si está activo. Máximo 3 activos a la vez.

const TONO = { hoy: 'success', programado: 'info', terminado: 'neutral', apagado: 'warning' };
const ESPERA_LENTA_MS = 8000;

/** Marco de teléfono con la imagen dentro, tal como se verá (sin recortes). */
const VistaPrevia = ({ src, vacio = 'Aquí se verá el cartel', children }) => (
  <div className="cartel-vista" aria-label="Vista previa del cartel en un teléfono" role="group">
    <div className="cartel-vista__marco">
      {src ? <img className="cartel-vista__img" src={src} alt="Vista previa del cartel" /> : children || <span className="cartel-vista__vacio">{vacio}</span>}
    </div>
  </div>
);

const FormularioCartel = ({ item, otros, onCerrar }) => {
  const dias = item ? diasDeCartel(item) : atajo(7);
  const [titulo, setTitulo] = useState(item?.titulo ?? '');
  const [desde, setDesde] = useState(dias.desde);
  const [hasta, setHasta] = useState(dias.hasta);
  const [activo, setActivo] = useState(item ? item.activo : true);
  const [imagen, setImagen] = useState(null); // { completa, src, ancho, alto } cuando se eligió una imagen nueva
  const [preparando, setPreparando] = useState(false);
  const [errores, setErrores] = useState({});
  const [guardando, setGuardando] = useState(false);
  const [lento, setLento] = useState(false);
  const [errorServidor, setErrorServidor] = useState('');
  const formRef = useRef(null);

  const elegirImagen = async (e) => {
    const archivo = e.target.files?.[0];
    if (!archivo) return;
    setPreparando(true);
    setErrores((x) => ({ ...x, imagen: undefined }));
    try {
      const r = await prepararImagenCartel(archivo);
      setImagen({ completa: r.completa, src: `data:image/jpeg;base64,${r.completa}`, ancho: r.ancho, alto: r.alto });
    } catch (err) {
      setImagen(null);
      setErrores((x) => ({ ...x, imagen: err.message }));
    } finally {
      setPreparando(false);
    }
  };

  const enviar = async (e) => {
    e.preventDefault();
    if (guardando || preparando) return;
    const r = validarCartel({ titulo, desde, hasta, activo }, otros);
    const nuevos = { ...r.errores };
    if (!item && !imagen) nuevos.imagen = 'Elige la imagen del cartel.';
    setErrores(nuevos);
    setErrorServidor('');
    if (Object.keys(nuevos).length > 0) {
      requestAnimationFrame(() => formRef.current?.querySelector('[aria-invalid="true"]')?.focus());
      return;
    }
    setGuardando(true);
    const aviso = setTimeout(() => setLento(true), ESPERA_LENTA_MS);
    try {
      if (item) await actualizar(item.id, r.valores, imagen?.completa || '');
      else await crear(r.valores, imagen.completa);
      clearTimeout(aviso);
      toast.success(item ? 'Cambios guardados.' : 'Cartel creado.');
      onCerrar();
    } catch (err) {
      clearTimeout(aviso);
      console.error('Cartel de Inicio: no se pudo guardar', err.causa || err);
      setErrorServidor(err.message);
      setLento(false);
      setGuardando(false);
    }
  };

  const horizontal = imagen && imagen.ancho > imagen.alto;
  const ponerAtajo = (dias) => { const a = atajo(dias); setDesde(a.desde); setHasta(a.hasta); setErrores((x) => ({ ...x, desde: undefined, hasta: undefined, activo: undefined })); };

  return (
    <Modal
      title={item ? 'Editar cartel' : 'Nuevo cartel'}
      onClose={guardando && !lento ? undefined : onCerrar}
      footer={
        <>
          <Button variant="secondary" onClick={onCerrar} disabled={guardando && !lento}>Cancelar</Button>
          <Button type="submit" form="form-cartel" loading={guardando}>{guardando ? 'Guardando…' : 'Guardar'}</Button>
        </>
      }
    >
      <form id="form-cartel" ref={formRef} onSubmit={enviar} noValidate>
        <div className="cartel-form">
          <div className="cartel-form__campos">
            <Field label="Título" hint={`Lo lee el lector de pantalla. De 2 a ${TITULO_MAX} letras. Ej.: Conoce a Romeo`} error={errores.titulo}>
              <input type="text" value={titulo} maxLength={TITULO_MAX + 20} onChange={(e) => { setTitulo(e.target.value); setErrores((x) => ({ ...x, titulo: undefined })); }} autoComplete="off" disabled={guardando} />
            </Field>

            <Field
              label={item ? 'Cambiar la imagen (si no eliges otra, se queda la actual)' : 'Imagen del cartel'}
              hint="Mejor vertical, de proporción 9:16 o 3:4. Se ajusta sola a 1280 px de alto."
              error={errores.imagen}
            >
              <input type="file" accept="image/png,image/jpeg,image/webp" onChange={elegirImagen} disabled={guardando} />
            </Field>
            {preparando && <p className="field__hint" role="status">Preparando la imagen…</p>}
            {horizontal && <p className="field__hint" role="status">Esta imagen es horizontal: en el teléfono se verá chica y con franjas. Para llenar la pantalla usa una vertical.</p>}

            <div className="two-cols">
              <Field label="Primer día" error={errores.desde}>
                <input type="date" value={desde} onChange={(e) => { setDesde(e.target.value); setErrores((x) => ({ ...x, desde: undefined, hasta: undefined, activo: undefined })); }} disabled={guardando} />
              </Field>
              <Field label="Último día" error={errores.hasta}>
                <input type="date" value={hasta} onChange={(e) => { setHasta(e.target.value); setErrores((x) => ({ ...x, hasta: undefined, activo: undefined })); }} disabled={guardando} />
              </Field>
            </div>
            <div className="cartel-atajos" role="group" aria-label="Fechas rápidas, contando desde hoy">
              {ATAJOS.map((a) => (
                <Button key={a.dias} type="button" variant="secondary" onClick={() => ponerAtajo(a.dias)} disabled={guardando}>{a.etiqueta}</Button>
              ))}
            </div>
            <p className="field__hint">Se muestra una vez al día a cada vecino, entre el primer y el último día (hora de Lima).</p>

            <Field label="Mostrar el cartel" hint={`Si lo apagas, no se muestra aunque estén las fechas. Puede haber ${MAX_ACTIVOS} carteles activos a la vez.`} error={errores.activo} className="field--check">
              <input type="checkbox" checked={activo} onChange={(e) => { setActivo(e.target.checked); setErrores((x) => ({ ...x, activo: undefined })); }} disabled={guardando} />
            </Field>
          </div>

          <VistaPrevia src={imagen?.src}>
            {item?.imagenVersion ? <Miniatura coleccion="carteles" id={item.id} version={item.imagenVersion} imagenId="completa" alt="Imagen actual del cartel" className="cartel-vista__img" /> : null}
          </VistaPrevia>
        </div>

        {lento && <p className="field__error" role="status">Está tardando más de lo normal. Revisa tu conexión: el cambio se aplicará cuando vuelva. Puedes cerrar esta ventana.</p>}
        {errorServidor && <p className="field__error" role="alert">{errorServidor}</p>}
      </form>
    </Modal>
  );
};

const ConfirmarEliminar = ({ item, onCerrar }) => {
  const [eliminando, setEliminando] = useState(false);
  const [error, setError] = useState('');
  const confirmar = async () => {
    setEliminando(true);
    setError('');
    try {
      await eliminar(item.id);
      toast.success('Cartel eliminado.');
      onCerrar();
    } catch (err) {
      console.error('Cartel de Inicio: no se pudo eliminar', err.causa || err);
      setError(err.message);
      setEliminando(false);
    }
  };
  return (
    <Modal
      title="Eliminar cartel"
      size="sm"
      onClose={eliminando ? undefined : onCerrar}
      footer={
        <>
          <Button variant="secondary" onClick={onCerrar} disabled={eliminando}>Cancelar</Button>
          <Button variant="danger" icon={Trash2} onClick={confirmar} loading={eliminando}>Eliminar</Button>
        </>
      }
    >
      <p>¿Eliminar el cartel <strong>{item.titulo || 'sin título'}</strong>? Se borra también su imagen, dejará de mostrarse en la app y no se puede deshacer.</p>
      {error && <p className="field__error" role="alert">{error}</p>}
    </Modal>
  );
};

const Carteles = () => {
  const [datos, setDatos] = useState({ estado: 'cargando', items: [] });
  const [intento, setIntento] = useState(0);
  const [dialogo, setDialogo] = useState(null); // { tipo: 'form' | 'eliminar', item }
  const [ahora, setAhora] = useState(() => Date.now());

  useEffect(() => escuchar(
    (items) => setDatos({ estado: 'listo', items }),
    (error) => { console.error('Cartel de Inicio: no se pudo leer', error); setDatos({ estado: 'error', items: [] }); },
  ), [intento]);

  // El estado depende de la hora: se refresca cada minuto para que «Programado» pase a «Se muestra hoy» sin recargar.
  useEffect(() => { const t = setInterval(() => setAhora(Date.now()), 60000); return () => clearInterval(t); }, []);

  const reintentar = () => { setDatos({ estado: 'cargando', items: [] }); setIntento((n) => n + 1); };
  const filas = useMemo(() => ordenarCarteles(datos.items, ahora), [datos.items, ahora]);
  const cerrar = () => setDialogo(null);
  const abrirNuevo = () => setDialogo({ tipo: 'form', item: null });
  const hoy = activosHoy(datos.items, ahora);

  return (
    <div>
      <PageHeader
        title="Cartel de Inicio"
        subtitle="El cartel que ven los vecinos casi a pantalla completa al abrir la app. Tú eliges la imagen y los días en que sale."
        actions={datos.estado === 'listo' && <Button icon={Plus} onClick={abrirNuevo}>Nuevo cartel</Button>}
      />

      {datos.estado === 'cargando' && <p className="cell-empty" role="status">Cargando los carteles…</p>}

      {datos.estado === 'error' && (
        <div className="card">
          <EmptyState
            icon={RefreshCw}
            title="No se pudieron cargar los carteles"
            text="Revisa tu conexión e inténtalo otra vez. Si sigue igual, comprueba que entraste con una cuenta de administrador."
            action={<Button icon={RefreshCw} onClick={reintentar}>Reintentar</Button>}
          />
        </div>
      )}

      {datos.estado === 'listo' && filas.length === 0 && (
        <div className="card">
          <EmptyState
            icon={GalleryVertical}
            title="Todavía no hay carteles"
            text="Crea el primero: elige una imagen vertical y los días en que se muestra. Cada vecino lo ve una vez al día."
            action={<Button icon={ImagePlus} onClick={abrirNuevo}>Crear el primer cartel</Button>}
          />
        </div>
      )}

      {datos.estado === 'listo' && filas.length > 0 && (
        <>
          <p className="cell-muted cartel-resumen" role="status">Hoy se muestran {hoy} de {MAX_ACTIVOS} carteles posibles. Cada vecino ve cada cartel una vez al día.</p>
          <Table caption="Carteles de Inicio">
            <thead>
              <tr>
                <th scope="col">Imagen</th>
                <th scope="col">Título</th>
                <th scope="col">Desde</th>
                <th scope="col">Hasta</th>
                <th scope="col">Estado</th>
                <th scope="col">Acciones</th>
              </tr>
            </thead>
            <tbody>
              {filas.map((c) => {
                const estado = estadoDe(c, ahora);
                return (
                  <tr key={c.id}>
                    <td><Miniatura coleccion="carteles" id={c.id} version={c.imagenVersion} imagenId="completa" alt="" className="thumb thumb--cartel" /></td>
                    <td className="cell-strong">{c.titulo || <span className="cell-muted">Sin título</span>}</td>
                    <td>{fechaCorta(aMs(c.desde))}</td>
                    <td>{fechaCorta(aMs(c.hasta))}</td>
                    <td><Badge tone={TONO[estado]}>{etiquetaDeEstado(estado)}</Badge></td>
                    <td>
                      <div className="row-actions">
                        <Button variant="text" icon={Edit2} onClick={() => setDialogo({ tipo: 'form', item: c })} aria-label={`Editar el cartel ${c.titulo}`}>Editar</Button>
                        <Button variant="text" icon={Trash2} className="btn--text-danger" onClick={() => setDialogo({ tipo: 'eliminar', item: c })} aria-label={`Eliminar el cartel ${c.titulo}`}>Eliminar</Button>
                      </div>
                    </td>
                  </tr>
                );
              })}
            </tbody>
          </Table>
        </>
      )}

      {dialogo?.tipo === 'form' && <FormularioCartel item={dialogo.item} otros={datos.items.filter((x) => x.id !== dialogo.item?.id)} onCerrar={cerrar} />}
      {dialogo?.tipo === 'eliminar' && <ConfirmarEliminar item={dialogo.item} onCerrar={cerrar} />}
    </div>
  );
};

export default Carteles;
