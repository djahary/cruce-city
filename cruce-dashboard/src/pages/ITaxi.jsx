import { useState, useEffect, useRef } from 'react';
import * as L from 'leaflet';
import 'leaflet/dist/leaflet.css';
import { Eye, Check, X, MapPin, Navigation, Users, AlertCircle, TrendingUp, ArrowRight, Car } from 'lucide-react';
import { Badge, Bento, Button, Card, EmptyState, Modal, PageHeader, Table, Tile } from '../components/ui';
import { aprobarSolicitudVerificada, leerIdentidadChofer, mensajeDeEscritura, rechazarSolicitudChofer } from '../privado/repositorio';
import { motivoSinAprobar } from '../privado/direccion';
import { useDireccion } from './solicitudes/useDireccion';
import DireccionSolicitud from './solicitudes/DireccionSolicitud';
import { identidadCompleta } from '../privado/indice';
import { darRegaloDeBienvenida, mensajeDeError, mensajeRegalo } from '../membresia/repositorio';
import toast from 'react-hot-toast';
import { db } from '../firebase/config';
import { collection, onSnapshot } from 'firebase/firestore';

const precioDe = (v) => (v.precioFinal > 0 ? v.precioFinal : (v.precioPropuestoPasajero || 0));
const tonoViajeActivo = (estado) => (['En Viaje', 'Aceptado', 'EnCamino'].includes(estado) ? 'info' : 'accent');

// Lista de viajes (activos o historial) con el mismo diseño.
const ListaViajes = ({ lista, vacio, historialVista }) => (
  lista.length === 0 ? (
    <p className="cell-empty">{vacio}</p>
  ) : (
    <ul className="trip-list">
      {lista.map(v => (
        <li key={v.id} className="trip">
          <div className="trip__head">
            <p className="cell-strong">{v.pasajeroNombre || "Pasajero"}</p>
            <span className="trip__price">S/ {precioDe(v).toFixed(2)}</span>
          </div>
          <p className="cell-muted">Chofer: {v.choferNombre || (historialVista ? "No asignado" : "Buscando chofer...")}</p>
          <p className="cell-muted trip__route">
            <MapPin size={14} aria-hidden="true" /> {v.origenNombre || "Origen"} <ArrowRight size={14} aria-hidden="true" /> {v.destinoNombre || "Destino"}
          </p>
          <Badge tone={historialVista ? (v.estado === 'Finalizado' ? 'success' : 'neutral') : tonoViajeActivo(v.estado)}>{v.estado}</Badge>
        </li>
      ))}
    </ul>
  )
);

// El nombre y la placa vienen de la base de datos: se escapan antes de ponerlos en el popup del mapa.
const escapar = (t) => String(t ?? '').replace(/[&<>"']/g, (c) => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' }[c]));

// Spec 010: DNI y fotos de documentos ya no están en el documento principal de la solicitud (lo lee cualquier vecino):
// viven en solicitudes_chofer/{uid}/documentos/identidad (solo dueño y admin). Se lee al abrir la solicitud.
// El componente se monta una vez por solicitud abierta, así que el estado de carga empieza de cero cada vez.
const ModalSolicitud = ({ solicitud, onClose, onAprobar, onRechazar }) => {
  const [identidad, setIdentidad] = useState({ estado: 'cargando', datos: null });
  // Spec 027: dirección privada y verificación en persona (sin la casilla marcada no se aprueba).
  const direccion = useDireccion('chofer', solicitud.id);
  const [verificada, setVerificada] = useState(false);

  useEffect(() => {
    let vigente = true;
    leerIdentidadChofer(solicitud.id)
      .then((datos) => { if (vigente) setIdentidad({ estado: datos ? 'listo' : 'sin-documentos', datos }); })
      .catch((error) => {
        console.error('Error leyendo documentos de identidad:', error);
        if (vigente) setIdentidad({ estado: 'error', datos: null });
      });
    return () => { vigente = false; };
  }, [solicitud.id]);

  const completa = identidad.estado === 'listo' && identidadCompleta(identidad.datos);
  const datos = identidad.datos;
  const motivo = motivoSinAprobar({ fase: direccion.fase, direccion: direccion.direccion, verificada });
  const puedeAprobar = completa && motivo === '';

  return (
    <Modal
      title={`Documentos de ${solicitud.nombre}`}
      size="lg"
      onClose={onClose}
      footer={
        <>
          <Button variant="danger" icon={X} onClick={() => onRechazar(solicitud.id)}>Rechazar</Button>
          {/* No se aprueba a un chofer sin haber podido ver su DNI y su licencia. */}
          <Button variant="success" icon={Check} onClick={() => onAprobar(solicitud.id)} disabled={!puedeAprobar} aria-describedby={puedeAprobar ? undefined : 'aprobar-motivo'}>Aprobar chofer</Button>
        </>
      }
    >
      <dl className="data-grid">
        <div className="data-item"><dt>DNI</dt><dd>{identidad.estado === 'listo' ? datos.dni : '—'}</dd></div>
        <div className="data-item"><dt>Placa del vehículo</dt><dd>{solicitud.placa}</dd></div>
        <div className="data-item"><dt>Marca / modelo</dt><dd>{solicitud.modelo}</dd></div>
        <div className="data-item"><dt>Color</dt><dd>{solicitud.color}</dd></div>
      </dl>

      <DireccionSolicitud estado={direccion} verificada={verificada} onVerificada={setVerificada} />
      {!puedeAprobar && completa && <p id="aprobar-motivo" className="note" role="status">Para aprobar: {motivo}</p>}

      <h3 className="section-title">Fotos de los documentos</h3>
      {identidad.estado === 'cargando' && <p className="cell-empty" role="status">Cargando documentos...</p>}
      {identidad.estado === 'error' && (
        <p className="cell-error" role="alert">No se pudieron leer los documentos de este vecino. No se puede aprobar hasta verlos; cierra y vuelve a abrir la solicitud.</p>
      )}
      {identidad.estado === 'sin-documentos' && (
        <p id="aprobar-motivo" className="cell-error" role="alert">Este vecino no subió el DNI ni la licencia. No se puede aprobar; puedes rechazar la solicitud.</p>
      )}
      {identidad.estado === 'listo' && (
        <div className="doc-grid">
          {[
            ['1. Foto del DNI', datos.fotoDni, 'DNI'],
            ['2. Foto del vehículo', solicitud.fotoVehiculo, 'Vehículo'],
            ['3. Licencia de conducir', datos.fotoLicencia, 'Licencia de conducir'],
          ].map(([titulo, foto, alt]) => (
            <figure key={titulo} className="doc-photo">
              <figcaption className="cell-muted">{titulo}</figcaption>
              <div className="doc-photo__frame">
                {foto
                  ? <img src={`data:image/jpeg;base64,${foto}`} alt={`${alt} de ${solicitud.nombre}`} />
                  : <p className="cell-empty">Sin foto</p>}
              </div>
            </figure>
          ))}
        </div>
      )}
    </Modal>
  );
};

const ITaxi = () => {
  const [activeTab, setActiveTab] = useState('viajes');
  const [solicitudes, setSolicitudes] = useState([]);
  const [viajes, setViajes] = useState([]);
  const [historial, setHistorial] = useState([]);
  const [tripViewMode, setTripViewMode] = useState('activos'); // 'activos' o 'historial'
  const [selectedRequest, setSelectedRequest] = useState(null);
  const [confirmandoChofer, setConfirmandoChofer] = useState(null); // solicitud de chofer que se está por aprobar
  const [aprobando, setAprobando] = useState(false);
  
  const [mapInstance, setMapInstance] = useState(null);
  const [activeDriversCount, setActiveDriversCount] = useState(0);
  const leafletMapInstanceRef = useRef(null);
  const markersRef = useRef({});

  // Inicialización de mapa de Leaflet
  useEffect(() => {
    if (activeTab !== 'viajes') return;

    const timer = setTimeout(() => {
      const container = document.getElementById('map-leaflet');
      if (!container) return;

      if (leafletMapInstanceRef.current) {
        leafletMapInstanceRef.current.remove();
        leafletMapInstanceRef.current = null;
        setMapInstance(null);
        markersRef.current = {};
      }

      // Pacasmayo / Cruce el Milagro
      const defaultCenter = [-7.3986, -79.4971];
      const mapInstance = L.map('map-leaflet', {
        zoomControl: false
      }).setView(defaultCenter, 15);

      // Teselas estándar de OpenStreetMap (CARTO ahora exige clave de API). En modo oscuro se oscurecen con CSS.
      L.tileLayer('https://tile.openstreetmap.org/{z}/{x}/{y}.png', {
        attribution: '&copy; OpenStreetMap contributors',
        maxZoom: 19
      }).addTo(mapInstance);

      L.control.zoom({
        position: 'bottomright'
      }).addTo(mapInstance);

      leafletMapInstanceRef.current = mapInstance;
      setMapInstance(mapInstance);
    }, 100);

    return () => clearTimeout(timer);
  }, [activeTab]);

  // Escuchar choferes activos en tiempo real para las estadísticas globales
  useEffect(() => {
    const unsubscribe = onSnapshot(collection(db, "choferes_activos"), (snapshot) => {
      let count = 0;
      snapshot.forEach((docSnap) => {
        const data = docSnap.data();
        if (data.online) {
          count++;
        }
      });
      setActiveDriversCount(count);
    });
    return () => unsubscribe();
  }, []);

  // Escuchar choferes activos en tiempo real en el mapa Leaflet
  useEffect(() => {
    if (!mapInstance || activeTab !== 'viajes') return;

    const unsubscribe = onSnapshot(collection(db, "choferes_activos"), (snapshot) => {
      const activeUids = new Set();

      snapshot.forEach((docSnap) => {
        const data = docSnap.data();
        if (data.online) {
          const { uid, latitude, longitude, nombre, placa } = data;
          activeUids.add(uid);

          if (latitude && longitude) {
            const pos = [latitude, longitude];

            const driverIconHtml = '<div class="driver-marker"></div>';
            const customIcon = L.divIcon({
              html: driverIconHtml,
              className: 'custom-driver-icon',
              iconSize: [20, 20],
              iconAnchor: [10, 10]
            });

            if (markersRef.current[uid]) {
              markersRef.current[uid].setLatLng(pos);
              markersRef.current[uid].getPopup().setContent(`<strong>${escapar(nombre)}</strong><br/>Placa: ${escapar(placa)}`);
            } else {
              const marker = L.marker(pos, { icon: customIcon })
                .addTo(mapInstance)
                .bindPopup(`<strong>${escapar(nombre)}</strong><br/>Placa: ${escapar(placa)}`);
              markersRef.current[uid] = marker;
            }
          }
        }
      });

      // Limpiar marcadores obsoletos
      Object.keys(markersRef.current).forEach((uid) => {
        if (!activeUids.has(uid)) {
          markersRef.current[uid].remove();
          delete markersRef.current[uid];
        }
      });
    });

    return () => unsubscribe();
  }, [activeTab, mapInstance]);

  // Escuchar viajes activos e historial en tiempo real
  useEffect(() => {
    const unsubscribe = onSnapshot(collection(db, "viajes"), (snapshot) => {
      const list = [];
      snapshot.forEach((docSnap) => {
        list.push({ id: docSnap.id, ...docSnap.data() });
      });
      
      // Filtrar viajes activos
      const activeList = list.filter(v => 
        v.estado === "Solicitado" || 
        v.estado === "ContraofertaPasajero" || 
        v.estado === "ContraofertaChofer" || 
        v.estado === "Aceptado" || 
        v.estado === "EnCamino" ||
        v.estado === "En Viaje"
      );
      
      // Filtrar historial de viajes
      const historyList = list.filter(v => 
        v.estado === "Finalizado" || 
        v.estado === "Cancelado"
      );
      
      setViajes(activeList);
      setHistorial(historyList);
    });
    return () => unsubscribe();
  }, []);

  // Escuchar solicitudes de registro pendientes
  useEffect(() => {
    const unsubscribe = onSnapshot(collection(db, "solicitudes_chofer"), (snapshot) => {
      const list = [];
      snapshot.forEach((docSnap) => {
        const data = docSnap.data();
        if (data.estado === "Pendiente") {
          list.push({ id: docSnap.id, ...data });
        }
      });
      setSolicitudes(list);
    });
    return () => unsubscribe();
  }, []);

  const handleAprobar = async (userId) => {
    setAprobando(true);
    try {
      // Spec 027: UN lote con el rol del vecino, la solicitud «Aprobado» y la verificación de la dirección sellada en la misma operación.
      await aprobarSolicitudVerificada({
        tipo: 'chofer', solicitudId: userId, usuarioUid: userId,
        camposUsuario: { esChofer: true, choferStatus: 'Aprobado' },
      });

      setSelectedRequest(null);
      setConfirmandoChofer(null);

      // Spec 023: regalo de bienvenida (solo con el cobro activo y una vez por cuenta). El rol ya quedó aprobado: si el regalo
      // falla no se revierte nada, se avisa y se puede dar con «Ajustar días» en Membresías.
      try {
        const regalo = await darRegaloDeBienvenida(userId, 'taxi');
        toast.success(`¡Solicitud aprobada con éxito! ${mensajeRegalo(regalo)}`, { duration: 8000 });
      } catch (errorRegalo) {
        toast.error(`Solicitud aprobada, pero el regalo de bienvenida no se pudo dar: ${mensajeDeError(errorRegalo)} Puedes darlo con «Ajustar días» en Membresías.`, { duration: 10000 });
      }
    } catch (error) {
      toast.error(mensajeDeEscritura(error));
    } finally {
      setAprobando(false);
    }
  };

  const handleRechazar = async (userId) => {
    if (!window.confirm(`¿Rechazar la solicitud de chofer de ${selectedRequest?.nombre || 'este vecino'}? Quedará marcada como rechazada.`)) return;
    try {
      // Spec 030: UNA transacción (perfil + solicitud + entrada de auditoría).
      await rechazarSolicitudChofer(userId, userId);

      toast.error("Solicitud rechazada");
      setSelectedRequest(null);
    } catch (error) {
      toast.error(mensajeDeEscritura(error));
    }
  };

  const averagePrice = viajes.length > 0 
    ? (viajes.reduce((acc, curr) => acc + (curr.precioFinal > 0 ? curr.precioFinal : (curr.precioPropuestoPasajero || 0)), 0) / viajes.length).toFixed(2)
    : "0.00";

  return (
    <div>
      <PageHeader title="iTaxi" subtitle="Seguimiento de viajes en tiempo real y aprobación de choferes." />

      <Bento aria-label="Resumen de iTaxi">
        <Tile variant="dato" span={3} icon={Users} value={activeDriversCount} title="Choferes en línea" />
        <Tile variant="dato" span={3} icon={Navigation} value={viajes.length} title="Viajes activos" />
        <Tile variant="dato" span={3} icon={AlertCircle} value={solicitudes.length} title="Solicitudes pendientes" />
        <Tile variant="dato" span={3} icon={TrendingUp} value={`S/ ${averagePrice}`} title="Tarifa promedio" />
      </Bento>

      <div className="tabs-container" role="tablist" aria-label="Secciones de iTaxi">
        <button role="tab" aria-selected={activeTab === 'viajes'} className={`tab-btn ${activeTab === 'viajes' ? 'active' : ''}`} onClick={() => setActiveTab('viajes')}>Viajes en vivo</button>
        <button role="tab" aria-selected={activeTab === 'solicitudes'} className={`tab-btn ${activeTab === 'solicitudes' ? 'active' : ''}`} onClick={() => setActiveTab('solicitudes')}>Aprobación de choferes</button>
      </div>

      {activeTab === 'viajes' && (
        <div className="grid-map">

          <section className="card card--map" aria-label="Mapa de choferes activos">
            <div className="card__head card__head--bar">
              <h2 className="card__title cell-inline"><MapPin className="text-warning" aria-hidden="true" /> Choferes activos (mapa)</h2>
              <Badge tone={activeDriversCount > 0 ? 'success' : 'neutral'}>{activeDriversCount} en línea</Badge>
            </div>
            {/* MAPA LEAFLET */}
            <div id="map-leaflet" className="map-leaflet" />
          </section>

          <Card title="Viajes">
            <div className="segmented" role="group" aria-label="Tipo de viajes">
              <button type="button" aria-pressed={tripViewMode === 'activos'} className={tripViewMode === 'activos' ? 'is-on' : ''} onClick={() => setTripViewMode('activos')}>
                Activos ({viajes.length})
              </button>
              <button type="button" aria-pressed={tripViewMode === 'historial'} className={tripViewMode === 'historial' ? 'is-on' : ''} onClick={() => setTripViewMode('historial')}>
                Historial ({historial.length})
              </button>
            </div>

            {tripViewMode === 'activos'
              ? <ListaViajes lista={viajes} vacio="No hay viajes activos en este momento." />
              : <ListaViajes lista={historial} historialVista vacio="No hay viajes finalizados o cancelados en el historial." />}
          </Card>
        </div>
      )}

      {activeTab === 'solicitudes' && (
        solicitudes.length === 0 ? (
          <div className="card">
            <EmptyState icon={Car} title="Sin solicitudes pendientes" text="Cuando un vecino pida ser chofer, aparecerá aquí para que lo apruebes." />
          </div>
        ) : (
          <Table caption="Solicitudes de choferes pendientes">
            <thead>
              <tr><th scope="col">Vecino aspirante</th><th scope="col">Placa</th><th scope="col">Estado</th><th scope="col">Documentación</th></tr>
            </thead>
            <tbody>
              {solicitudes.map(item => (
                <tr key={item.id}>
                  <td>
                    <p className="cell-strong">{item.nombre}</p>
                    <p className="cell-muted">{[item.modelo, item.color].filter(Boolean).join(' · ') || 'Vehículo sin datos'}</p>
                  </td>
                  <td className="cell-strong">{item.placa}</td>
                  <td><Badge tone="accent">{item.estado}</Badge></td>
                  <td>
                    <Button variant="secondary" icon={Eye} onClick={() => setSelectedRequest(item)} aria-label={`Ver documentos de ${item.nombre}`}>Ver documentos</Button>
                  </td>
                </tr>
              ))}
            </tbody>
          </Table>
        )
      )}

      {/* MODAL DETALLES DOCUMENTACION */}
      {selectedRequest && !confirmandoChofer && (
        <ModalSolicitud
          key={selectedRequest.id}
          solicitud={selectedRequest}
          onClose={() => setSelectedRequest(null)}
          onAprobar={() => setConfirmandoChofer(selectedRequest)}
          onRechazar={handleRechazar}
        />
      )}

      {confirmandoChofer && (
        <Modal
          title={`¿Aprobar a ${confirmandoChofer.nombre || 'este vecino'} como chofer?`}
          size="sm"
          onClose={aprobando ? () => {} : () => setConfirmandoChofer(null)}
          footer={
            <>
              <Button variant="secondary" onClick={() => setConfirmandoChofer(null)} disabled={aprobando}>Cancelar</Button>
              <Button variant="success" icon={Check} loading={aprobando} onClick={() => handleAprobar(confirmandoChofer.id)}>{aprobando ? 'Aprobando…' : 'Aprobar chofer'}</Button>
            </>
          }
        >
          <p className="cell-muted modal-lead">
            <strong>{confirmandoChofer.nombre || 'Este vecino'}</strong> podrá activarse y recibir viajes con su vehículo
            {confirmandoChofer.placa ? ` (placa ${confirmandoChofer.placa})` : ''}. Si el cobro de la membresía está encendido,
            también recibirá sus días gratis de bienvenida (una sola vez).
          </p>
          <p className="cell-muted">Confirmas que <strong>verificaste en persona</strong> la dirección de esta solicitud; queda anotado que fuiste tú y cuándo.</p>
        </Modal>
      )}
    </div>
  );
};

export default ITaxi;
