import { useEffect, useMemo, useRef, useState } from 'react';
import { Plus, Edit2, Trash2, Landmark, MapPin, RefreshCw } from 'lucide-react';
import toast from 'react-hot-toast';
import { Button, EmptyState, Field, Modal, PageHeader, Table } from '../components/ui';
import { validarAutoridad, validarLider } from '../directorio/validacion';
import { actualizar, crear, eliminar, escuchar } from '../directorio/repositorio';

// Directorio de la app de vecinos (spec 018). Datos reales de Firestore: nada de ejemplos fijos.
// Emergencias no existe (decisión 0013). Contrato de campos: sdd/specs/018-directorio-real/plan-admin-movil.md §2.

const ORDEN = new Intl.Collator('es', { sensitivity: 'base', numeric: true });
const porNombre = (a, b) => ORDEN.compare(a.nombreApellido, b.nombreApellido);

const SECCIONES = {
  autoridades: {
    nombre: 'Autoridades',
    icono: Landmark,
    nuevo: 'Nueva autoridad',
    tituloEditar: 'Editar autoridad',
    vacio: { titulo: 'Todavía no hay autoridades', texto: 'Agrega la primera autoridad y aparecerá en el Directorio de la app.', accion: 'Agregar autoridad' },
    campos: [
      { campo: 'cargo', etiqueta: 'Cargo', ayuda: 'Ej.: Teniente Gobernador' },
      { campo: 'nombreApellido', etiqueta: 'Nombre y apellido', ayuda: 'Ej.: Juan Pérez Rojas' },
      { campo: 'celular', etiqueta: 'Celular (opcional)', ayuda: 'Si lo dejas vacío, la app no muestra número. 9 números y empieza con 9. Ej.: 987654321', tipo: 'tel', modo: 'numeric', largo: 20, opcional: true },
    ],
    columnas: [{ campo: 'cargo', titulo: 'Cargo' }, { campo: 'nombreApellido', titulo: 'Nombre y apellido' }, { campo: 'celular', titulo: 'Celular', opcional: true }],
    validar: validarAutoridad,
    orden: (a, b) => ORDEN.compare(a.cargo, b.cargo) || porNombre(a, b),
    quien: (it) => it.nombreApellido || it.cargo || 'esta autoridad',
    detalle: (it) => (it.cargo ? ` (${it.cargo})` : ''),
  },
  lideres: {
    nombre: 'Líderes de calle',
    icono: MapPin,
    nuevo: 'Nuevo líder',
    tituloEditar: 'Editar líder de calle',
    vacio: { titulo: 'Todavía no hay líderes de calle', texto: 'Agrega el primer líder y su celular aparecerá en el Directorio de la app.', accion: 'Agregar líder' },
    campos: [
      { campo: 'calle', etiqueta: 'Calle o sector', ayuda: 'Ej.: Jirón Los Olivos' },
      { campo: 'nombreApellido', etiqueta: 'Nombre y apellido', ayuda: 'Ej.: María Vargas Torres' },
      { campo: 'celular', etiqueta: 'Celular', ayuda: '9 números y empieza con 9. Ej.: 987654321', tipo: 'tel', modo: 'numeric', largo: 20 },
    ],
    columnas: [{ campo: 'calle', titulo: 'Calle o sector' }, { campo: 'nombreApellido', titulo: 'Nombre y apellido' }, { campo: 'celular', titulo: 'Celular' }],
    validar: validarLider,
    orden: (a, b) => ORDEN.compare(a.calle, b.calle) || porNombre(a, b),
    quien: (it) => it.nombreApellido || it.calle || 'este líder',
    detalle: (it) => (it.calle ? ` (${it.calle})` : ''),
  },
};
const CLAVES = Object.keys(SECCIONES);
const ESPERA_LENTA_MS = 8000;

const valorInicial = (seccion, item) =>
  seccion.campos.reduce((m, { campo }) => ({ ...m, [campo]: item?.[campo] ?? '' }), {});

/** Crear y editar comparten formulario. Se monta solo al abrirse, así que el estado nace limpio cada vez. */
const FormularioContacto = ({ clave, item, onCerrar }) => {
  const seccion = SECCIONES[clave];
  const [valores, setValores] = useState(() => valorInicial(seccion, item));
  const [errores, setErrores] = useState({});
  const [guardando, setGuardando] = useState(false);
  const [lento, setLento] = useState(false);
  const [errorServidor, setErrorServidor] = useState('');
  const formRef = useRef(null);

  const cambiar = (campo) => (e) => {
    setValores((v) => ({ ...v, [campo]: e.target.value }));
    if (errores[campo]) setErrores((er) => ({ ...er, [campo]: undefined }));
  };

  const enviar = async (e) => {
    e.preventDefault();
    if (guardando) return;
    const r = seccion.validar(valores);
    setErrores(r.errores);
    setErrorServidor('');
    if (!r.ok) {
      // Foco en el primer campo con error, cuando ya se pintó.
      requestAnimationFrame(() => formRef.current?.querySelector('[aria-invalid="true"]')?.focus());
      return;
    }
    setGuardando(true);
    const aviso = setTimeout(() => setLento(true), ESPERA_LENTA_MS);
    try {
      if (item) await actualizar(clave, item.id, r.valores);
      else await crear(clave, r.valores);
      clearTimeout(aviso);
      toast.success(item ? 'Cambios guardados.' : 'Contacto agregado al Directorio.');
      onCerrar();
    } catch (err) {
      clearTimeout(aviso);
      console.error('Directorio: no se pudo guardar', err.causa || err);
      setErrorServidor(err.message);
      setLento(false);
      setGuardando(false);
    }
  };

  return (
    <Modal
      title={item ? seccion.tituloEditar : seccion.nuevo}
      // Mientras guarda no se cierra (se perdería el resultado); si tarda demasiado, sí se deja cerrar.
      onClose={guardando && !lento ? undefined : onCerrar}
      footer={
        <>
          <Button variant="secondary" onClick={onCerrar} disabled={guardando && !lento}>Cancelar</Button>
          <Button type="submit" form="form-directorio" loading={guardando}>{guardando ? 'Guardando…' : 'Guardar'}</Button>
        </>
      }
    >
      <form id="form-directorio" ref={formRef} onSubmit={enviar} noValidate>
        <p className="cell-muted modal-lead">{seccion.campos.some((c) => c.opcional) ? 'Todos los campos son obligatorios, menos el celular.' : 'Todos los campos son obligatorios.'}</p>
        {seccion.campos.map(({ campo, etiqueta, ayuda, tipo = 'text', modo, largo = 80 }) => (
          <Field key={campo} label={etiqueta} hint={ayuda} error={errores[campo]}>
            <input
              type={tipo}
              inputMode={modo}
              value={valores[campo]}
              onChange={cambiar(campo)}
              maxLength={largo}
              autoComplete="off"
              disabled={guardando}
            />
          </Field>
        ))}
        {lento && (
          <p className="field__error" role="status">
            Está tardando más de lo normal. Revisa tu conexión: el cambio se aplicará cuando vuelva. Puedes cerrar esta ventana.
          </p>
        )}
        {errorServidor && <p className="field__error" role="alert">{errorServidor}</p>}
      </form>
    </Modal>
  );
};

const ConfirmarEliminar = ({ clave, item, onCerrar }) => {
  const seccion = SECCIONES[clave];
  const [eliminando, setEliminando] = useState(false);
  const [error, setError] = useState('');

  const confirmar = async () => {
    setEliminando(true);
    setError('');
    try {
      await eliminar(clave, item.id);
      toast.success('Contacto eliminado.');
      onCerrar();
    } catch (err) {
      console.error('Directorio: no se pudo eliminar', err.causa || err);
      setError(err.message);
      setEliminando(false);
    }
  };

  return (
    <Modal
      title="Eliminar contacto"
      size="sm"
      onClose={eliminando ? undefined : onCerrar}
      footer={
        <>
          <Button variant="secondary" onClick={onCerrar} disabled={eliminando}>Cancelar</Button>
          <Button variant="danger" icon={Trash2} onClick={confirmar} loading={eliminando}>Eliminar</Button>
        </>
      }
    >
      <p>
        ¿Eliminar a <strong>{seccion.quien(item)}</strong>{seccion.detalle(item)}? Dejará de verse en el Directorio de la app y no se puede deshacer.
      </p>
      {error && <p className="field__error" role="alert">{error}</p>}
    </Modal>
  );
};

const Directorio = () => {
  const [clave, setClave] = useState('autoridades');
  const [datos, setDatos] = useState({
    autoridades: { estado: 'cargando', items: [] },
    lideres: { estado: 'cargando', items: [] },
  });
  const [intento, setIntento] = useState(0);
  const [dialogo, setDialogo] = useState(null); // { tipo: 'form' | 'eliminar', clave, item }

  // Escucha en vivo las dos colecciones; cada tarjeta de pestaña muestra su conteo aunque no esté abierta.
  useEffect(() => {
    const bajas = CLAVES.map((c) =>
      escuchar(
        c,
        (items) => setDatos((d) => ({ ...d, [c]: { estado: 'listo', items } })),
        (error) => {
          console.error(`Directorio: no se pudo leer ${c}`, error);
          setDatos((d) => ({ ...d, [c]: { estado: 'error', items: [] } }));
        },
      ),
    );
    return () => bajas.forEach((baja) => baja());
  }, [intento]);

  const reintentar = () => {
    setDatos({ autoridades: { estado: 'cargando', items: [] }, lideres: { estado: 'cargando', items: [] } });
    setIntento((n) => n + 1);
  };

  const seccion = SECCIONES[clave];
  const { estado, items } = datos[clave];
  const filas = useMemo(() => [...items].sort(seccion.orden), [items, seccion]);
  const cerrarDialogo = () => setDialogo(null);
  const abrirNuevo = () => setDialogo({ tipo: 'form', clave, item: null });
  const Icono = seccion.icono;

  return (
    <div>
      <PageHeader
        title="Directorio"
        subtitle="Las autoridades y los líderes de calle que ven los vecinos en la app. Lo que cambies aquí se ve en la app."
        actions={estado === 'listo' && <Button icon={Plus} onClick={abrirNuevo}>{seccion.nuevo}</Button>}
      />

      <div className="tabs-container" role="tablist" aria-label="Tipo de contacto">
        {CLAVES.map((c) => (
          <button
            key={c}
            id={`pestana-${c}`}
            role="tab"
            aria-selected={clave === c}
            aria-controls="panel-directorio"
            className={`tab-btn ${clave === c ? 'active' : ''}`}
            onClick={() => setClave(c)}
          >
            {SECCIONES[c].nombre}{datos[c].estado === 'listo' ? ` (${datos[c].items.length})` : ''}
          </button>
        ))}
      </div>

      <div id="panel-directorio" role="tabpanel" aria-labelledby={`pestana-${clave}`}>
        {estado === 'cargando' && <p className="cell-empty" role="status">Cargando el directorio…</p>}

        {estado === 'error' && (
          <div className="card">
            <EmptyState
              icon={RefreshCw}
              title="No se pudo cargar el directorio"
              text="Revisa tu conexión e inténtalo otra vez. Si sigue igual, comprueba que entraste con una cuenta de administrador."
              action={<Button icon={RefreshCw} onClick={reintentar}>Reintentar</Button>}
            />
          </div>
        )}

        {estado === 'listo' && filas.length === 0 && (
          <div className="card">
            <EmptyState
              icon={Icono}
              title={seccion.vacio.titulo}
              text={seccion.vacio.texto}
              action={<Button icon={Plus} onClick={abrirNuevo}>{seccion.vacio.accion}</Button>}
            />
          </div>
        )}

        {estado === 'listo' && filas.length > 0 && (
          <Table caption={`Directorio: ${seccion.nombre}`}>
            <thead>
              <tr>
                {seccion.columnas.map((col) => <th key={col.campo} scope="col">{col.titulo}</th>)}
                <th scope="col">Acciones</th>
              </tr>
            </thead>
            <tbody>
              {filas.map((item) => (
                <tr key={item.id}>
                  {seccion.columnas.map((col, i) => (
                    <td key={col.campo} className={i === 0 ? 'cell-strong' : undefined}>
                      {item[col.campo] || <span className="cell-muted">{col.opcional ? 'Sin celular' : 'Sin dato'}</span>}
                    </td>
                  ))}
                  <td>
                    <div className="row-actions">
                      <Button variant="text" icon={Edit2} onClick={() => setDialogo({ tipo: 'form', clave, item })} aria-label={`Editar a ${seccion.quien(item)}`}>Editar</Button>
                      <Button variant="text" icon={Trash2} className="btn--text-danger" onClick={() => setDialogo({ tipo: 'eliminar', clave, item })} aria-label={`Eliminar a ${seccion.quien(item)}`}>Eliminar</Button>
                    </div>
                  </td>
                </tr>
              ))}
            </tbody>
          </Table>
        )}
      </div>

      {dialogo?.tipo === 'form' && <FormularioContacto clave={dialogo.clave} item={dialogo.item} onCerrar={cerrarDialogo} />}
      {dialogo?.tipo === 'eliminar' && <ConfirmarEliminar clave={dialogo.clave} item={dialogo.item} onCerrar={cerrarDialogo} />}
    </div>
  );
};

export default Directorio;
