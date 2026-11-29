import { useState, useEffect } from 'react';
import {
  Users, Store, ShoppingBag, Inbox, Car, Newspaper,
  MessageSquare, Navigation, HardHat, Sun, Lightbulb, Plus, Save
} from 'lucide-react';
import { Link } from 'react-router-dom';
import toast from 'react-hot-toast';
import { db } from '../firebase/config';
import { collection, getDocs, getDoc, doc, setDoc } from 'firebase/firestore';
import { Bento, Button, Field, Modal, Tile, TileItem, TileMore } from '../components/ui';
import { indiceDatoDeHoy } from '../datoDelDia';
import { contarVencidos } from '../limpieza/repositorio';
import { hayVencidos } from '../limpieza/plazos';

const ACTIVE_TRIP_STATES = ['Solicitado', 'ContraofertaPasajero', 'ContraofertaChofer', 'Aceptado', 'EnCamino', 'En Viaje'];

const Dashboard = () => {
  const [s, setS] = useState({
    usuarios: 0, vendedores: 0, choferes: 0, solicitudes: 0, productos: 0,
    noticias: 0, obras: 0, obrasProgreso: 0, obrasEjecucion: 0, obrasFinalizadas: 0,
    choferesOnline: 0, viajesActivos: 0, posts: 0, quejas: 0, sugerencias: 0, reclamos: 0,
    pendientes: []
  });
  // Datos del día que la app muestra (appConfig/home.datosEducativos)
  const [datos, setDatos] = useState([]);
  const [nuevoDato, setNuevoDato] = useState(null); // null = modal cerrado
  // Spec 031: aviso cuando hay datos que ya pasaron su plazo (sin las capturas de Yape, que obligan a leer pagos con foto; esas se ven en Limpieza)
  const [vencidos, setVencidos] = useState(false);
  useEffect(() => {
    let vigente = true;
    contarVencidos(Date.now(), { soloLivianos: true }).then((l) => { if (vigente) setVencidos(hayVencidos(l)); }).catch(() => {});
    return () => { vigente = false; };
  }, []);

  const fetchStats = async () => {
    try {
      const usersSnap = await getDocs(collection(db, 'users'));
      const vendedores = usersSnap.docs.filter(d => d.data().esVendedor === true).length;
      const choferes = usersSnap.docs.filter(d => d.data().esChofer === true).length;

      const [reqSnap, prodSnap, noticiasSnap, obrasSnap, chofSnap, viajesSnap, postsSnap, homeSnap] = await Promise.all([
        getDocs(collection(db, 'solicitudes_vendedor')),
        getDocs(collection(db, 'productos')),
        getDocs(collection(db, 'noticias')),
        getDocs(collection(db, 'obras')),
        getDocs(collection(db, 'choferes_activos')),
        getDocs(collection(db, 'viajes')),
        getDocs(collection(db, 'publicaciones')),
        getDoc(doc(db, 'appConfig', 'home')),
      ]);
      setDatos(homeSnap.exists() && Array.isArray(homeSnap.data().datosEducativos) ? homeSnap.data().datosEducativos : []);

      const progresos = obrasSnap.docs.map(d => Number(d.data().progreso) || 0);
      const avg = progresos.length ? Math.round(progresos.reduce((a, b) => a + b, 0) / progresos.length) : 0;

      setS({
        usuarios: usersSnap.size, vendedores, choferes,
        solicitudes: reqSnap.size, productos: prodSnap.size, noticias: noticiasSnap.size,
        obras: obrasSnap.size, obrasProgreso: avg,
        obrasEjecucion: obrasSnap.docs.filter(d => d.data().estado === 'En Ejecución').length,
        obrasFinalizadas: obrasSnap.docs.filter(d => d.data().estado === 'Finalizado').length,
        choferesOnline: chofSnap.docs.filter(d => d.data().online === true).length,
        viajesActivos: viajesSnap.docs.filter(d => ACTIVE_TRIP_STATES.includes(d.data().estado)).length,
        posts: postsSnap.size,
        quejas: postsSnap.docs.filter(d => d.data().tipo === 'Queja').length,
        sugerencias: postsSnap.docs.filter(d => d.data().tipo === 'Sugerencia').length,
        reclamos: postsSnap.docs.filter(d => d.data().tipo === 'Reclamo').length,
        // Primeras solicitudes de vendedor (ya descargadas arriba) para el tile "Por aprobar".
        pendientes: reqSnap.docs.slice(0, 3).map(d => ({
          id: d.id,
          nombre: d.data().nombreNegocio || d.data().nombre || 'Solicitud sin nombre'
        })),
      });
    } catch (e) {
      console.error('Error fetching dashboard statistics:', e);
    }
  };

  const guardarDato = async (e) => {
    e.preventDefault();
    const texto = (nuevoDato || '').trim();
    if (!texto) { toast.error('Escribe el dato antes de guardar'); return; }
    const lista = [...datos, texto];
    try {
      await setDoc(doc(db, 'appConfig', 'home'), { datosEducativos: lista }, { merge: true });
      setDatos(lista);
      setNuevoDato(null);
      toast.success('Dato agregado a la lista de la app');
    } catch {
      toast.error('No se pudo guardar el dato');
    }
  };

  useEffect(() => { fetchStats(); }, []);

  const fecha = new Date().toLocaleDateString('es-ES', { weekday: 'long', day: 'numeric', month: 'long' });
  const vecinosComunes = Math.max(0, s.usuarios - s.vendedores - s.choferes);
  const indiceDatoHoy = indiceDatoDeHoy(datos.length);
  const maxPost = Math.max(s.quejas, s.sugerencias, s.reclamos, 1);

  return (
    <div>
      <h1 className="sr-only">Resumen</h1>

      {vencidos && (
        <p className="aviso-vencidos" role="status">
          Hay datos que ya pasaron su plazo; bórralos en <Link to="/limpieza">Limpieza</Link>.
        </p>
      )}

      <Bento aria-label="Resumen de Cruce City">
        {/* Fila 1: saludo, acción principal (el único tile sólido) y acceso a obras */}
        <Tile
          variant="calido" span={6} icon={Sun}
          title="Hola, Administrador 👋"
          text={fecha}
          className="tile--capitalize"
        >
          <p className="tile__text tile__text--plain">Panel de control · Cruce el Milagro</p>
        </Tile>
        <Tile
          variant="destacado" span={3} icon={Newspaper} to="/noticias"
          title="Publicar una noticia" text="Avisa a los vecinos"
        />
        <Tile
          variant="accion" span={3} icon={HardHat} to="/obras"
          title="Registrar avance de obra" text="Actualiza el plan de obras"
        />

        {/* Filas 2-3: datos clave */}
        <Tile variant="dato" span={3} icon={Users} value={s.usuarios} title="Vecinos" />
        <Tile variant="dato" span={3} icon={Store} value={s.vendedores} title="Vendedores" />
        <Tile variant="dato" span={3} icon={ShoppingBag} value={s.productos} title="Productos" />
        <Tile variant="dato" span={3} icon={Inbox} value={s.solicitudes} title="Solicitudes" />
        <Tile variant="dato" span={3} icon={Car} value={s.choferesOnline} title="Choferes en línea" />
        <Tile variant="dato" span={3} icon={Navigation} value={s.viajesActivos} title="Viajes activos" />

        {/* Pendientes por aprobar */}
        <Tile
          variant="lista" span={6} rows={2} title="Por aprobar"
          text={s.solicitudes === 0 ? 'No hay solicitudes de vendedores. ¡Todo al día!' : `${s.solicitudes} solicitudes de vendedores`}
        >
          {s.pendientes.length > 0 && (
            <ul className="tile__list">
              {s.pendientes.map((p) => <TileItem key={p.id} meta="Vendedor">{p.nombre}</TileItem>)}
            </ul>
          )}
          <TileMore to="/tienda" />
        </Tile>

        {/* Distribución de usuarios */}
        <Tile variant="lista" span={6} title={`${s.usuarios} usuarios registrados`}>
          <div className="segments" role="img" aria-label={`${vecinosComunes} vecinos, ${s.vendedores} vendedores y ${s.choferes} choferes`}>
            {vecinosComunes > 0 && <div className="segments__part seg-1" style={{ flex: vecinosComunes }} />}
            {s.vendedores > 0 && <div className="segments__part seg-2" style={{ flex: s.vendedores }} />}
            {s.choferes > 0 && <div className="segments__part seg-3" style={{ flex: s.choferes }} />}
          </div>
          <div className="legend">
            <Legend tone="seg-1" label="Vecinos" value={vecinosComunes} />
            <Legend tone="seg-2" label="Vendedores" value={s.vendedores} />
            <Legend tone="seg-3" label="Choferes" value={s.choferes} />
          </div>
        </Tile>

        {/* Moderación del muro */}
        <Tile variant="lista" span={6} title={`Publicaciones del muro: ${s.posts}`}>
          <Bar label="Quejas" count={s.quejas} max={maxPost} tone="error" />
          <Bar label="Sugerencias" count={s.sugerencias} max={maxPost} tone="success" />
          <Bar label="Reclamos" count={s.reclamos} max={maxPost} tone="warning" />
          <TileMore to="/comunidad" />
        </Tile>

        {/* Avance de obras */}
        <Tile variant="lista" span={6} title="Avance de obras">
          <div className="tile__stat">
            <span className="tile__value">{s.obrasProgreso}%</span>
            <span className="cell-muted">promedio de {s.obras} proyectos</span>
          </div>
          <div className="progress" role="progressbar" aria-label="Progreso promedio de las obras" aria-valuenow={s.obrasProgreso} aria-valuemin="0" aria-valuemax="100">
            <div className="progress__bar" style={{ width: `${s.obrasProgreso}%` }} />
          </div>
          <div className="mini-stats">
            <MiniStat label="En ejecución" value={s.obrasEjecucion} />
            <MiniStat label="Finalizadas" value={s.obrasFinalizadas} />
            <MiniStat label="Noticias" value={s.noticias} />
          </div>
        </Tile>

        {/* Dato del día: el mismo para todos los vecinos (fórmula de la decisión 0010) */}
        <Tile
          variant="calido" span={12} icon={Lightbulb}
          title="Dato del día · en la app hoy"
          text={datos.length === 0
            ? 'Todavía no hay datos. Agrega el primero para que los vecinos lo vean en la app.'
            : `Dato n.º ${indiceDatoHoy + 1} de ${datos.length}. Mañana la app mostrará el siguiente de la lista.`}
        >
          {datos.length > 0 && <p className="tile__quote">{datos[indiceDatoHoy]}</p>}
          <div className="row-actions">
            <Button variant="secondary" icon={Plus} onClick={() => setNuevoDato('')}>Agregar dato</Button>
            <TileMore to="/noticias?tab=datos">Editar todos los datos</TileMore>
          </div>
        </Tile>

        {/* Accesos rápidos */}
        <Tile variant="accion" span={4} icon={Store} to="/tienda" title="Tienda" label="Ir a la tienda" />
        <Tile variant="accion" span={4} icon={Car} to="/itaxi" title="iTaxi" label="Ir a iTaxi" />
        <Tile variant="accion" span={4} icon={MessageSquare} to="/comunidad" title="Comunidad" label="Ir a la comunidad" />
      </Bento>

      {nuevoDato !== null && (
        <Modal
          title="Agregar dato del día"
          onClose={() => setNuevoDato(null)}
          footer={
            <>
              <Button variant="secondary" onClick={() => setNuevoDato(null)}>Cancelar</Button>
              <Button type="submit" form="form-dato-dashboard" icon={Save}>Guardar dato</Button>
            </>
          }
        >
          <form id="form-dato-dashboard" onSubmit={guardarDato}>
            <p className="cell-muted modal-lead">Se suma al final de la lista de la app. No envía avisos a los vecinos y puede cambiar el dato de hoy.</p>
            <Field label="Texto del dato">
              <textarea rows="4" value={nuevoDato} onChange={(e) => setNuevoDato(e.target.value)} placeholder="Ej: ¿Sabías que en Pacasmayo se practica windsurf?" required></textarea>
            </Field>
          </form>
        </Modal>
      )}
    </div>
  );
};

const Legend = ({ tone, label, value }) => (
  <div className="legend__item">
    <span className={`legend__dot ${tone}`} aria-hidden="true" />
    <span className="cell-muted">{label}</span>
    <strong>{value}</strong>
  </div>
);

const Bar = ({ label, count, max, tone }) => (
  <div className="bar">
    <div className="bar__head">
      <span>{label}</span>
      <strong>{count}</strong>
    </div>
    <div className={`progress progress--${tone}`} role="progressbar" aria-label={label} aria-valuenow={count} aria-valuemin="0" aria-valuemax={max}>
      <div className="progress__bar" style={{ width: `${(count / max) * 100}%` }} />
    </div>
  </div>
);

const MiniStat = ({ label, value }) => (
  <div className="mini-stat">
    <p className="mini-stat__value">{value}</p>
    <p className="mini-stat__label">{label}</p>
  </div>
);

export default Dashboard;
