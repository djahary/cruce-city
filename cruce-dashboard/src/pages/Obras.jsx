import { useState, useEffect } from 'react';
import { db } from '../firebase/config';
import { 
  collection, 
  getDocs, 
  doc, 
  setDoc, 
  updateDoc,
  getDoc
} from 'firebase/firestore';
import { Plus, Edit2, ListPlus, Trash2, HardHat, Save } from 'lucide-react';
import { Badge, Button, EmptyState, Field, Modal, PageHeader, Table } from '../components/ui';
import toast from 'react-hot-toast';
import Miniatura from '../imagenes/Miniatura';
import { prepararImagenes } from '../imagenes/comprimir';
import { decidirImagenes } from '../imagenes/plan';
import { esUrlRemota } from '../imagenes/contrato';
import { imagenesDelPrincipal } from '../imagenes/lectura';
import { borrarDocumentoConImagenes, guardarDocumentoConImagenes } from '../imagenes/repositorio';

const Obras = () => {
  const [obras, setObras] = useState([]);
  const [loading, setLoading] = useState(false);
  const [showModal, setShowModal] = useState(false);
  const [showUpdateModal, setShowUpdateModal] = useState(false);
  const [currentObra, setCurrentObra] = useState(null);

  // Form states for new/edit Obra
  const [isEditing, setIsEditing] = useState(false);
  const [obraTitle, setObraTitle] = useState('');
  const [obraStatus, setObraStatus] = useState('En Planificación');
  const [obraDescription, setObraDescription] = useState('');
  const [obraImage, setObraImage] = useState('');
  const [obraImageSource, setObraImageSource] = useState('url'); // 'url' | 'upload'
  // Spec 022: la foto subida se guarda fuera del documento (miniatura + completa en `imagenes/*`).
  const [obraFotos, setObraFotos] = useState(null); // { mini, completa, vista }
  const [fotoTocada, setFotoTocada] = useState(false);
  const [obraProgress, setObraProgress] = useState(0);

  // Timeline update states
  const [timelineMessage, setTimelineMessage] = useState('');
  const [timelineProgress, setTimelineProgress] = useState(0);
  const [timelineStatusChange, setTimelineStatusChange] = useState('Mantener Estado Actual');

  const notifyAllUsers = async (titulo, descripcion, tipo) => {
    try {
      const usersSnapshot = await getDocs(collection(db, "users"));
      const promises = [];
      usersSnapshot.forEach((userDoc) => {
        const notifRef = doc(collection(db, "users", userDoc.id, "notificaciones"));
        promises.push(setDoc(notifRef, {
          titulo,
          descripcion,
          timestamp: Date.now(),
          tipo,
          leida: false
        }));
      });
      await Promise.all(promises);
      console.log("Notifications dispatched successfully to all users.");
    } catch (error) {
      console.error("Error sending notifications to all users:", error);
    }
  };

  useEffect(() => {
    fetchObras();
  }, []);

  const fetchObras = async () => {
    setLoading(true);
    try {
      const querySnapshot = await getDocs(collection(db, "obras"));
      const list = [];
      querySnapshot.forEach((doc) => {
        list.push({ id: doc.id, ...doc.data() });
      });
      setObras(list);
    } catch (error) {
      console.error("Error fetching works:", error);
      toast.error("Error al cargar obras de Firestore");
    } finally {
      setLoading(false);
    }
  };

  const handleImageUpload = async (e) => {
    const file = e.target.files[0];
    if (!file) return;
    try {
      const { mini, completa } = await prepararImagenes(file);
      setObraFotos({ mini, completa, vista: `data:image/jpeg;base64,${completa}` });
      setFotoTocada(true);
      toast.success("Foto de obra cargada y optimizada");
    } catch (error) {
      toast.error(error.message);
    }
  };

  const getStatusTone = (estado) => {
    switch(estado) {
      case 'Finalizado': return 'success';
      case 'En Ejecución': return 'warning';
      case 'En Planificación': return 'info';
      default: return 'neutral';
    }
  };

  const handleOpenAddModal = () => {
    setIsEditing(false);
    setObraTitle('');
    setObraStatus('En Planificación');
    setObraDescription('');
    setObraImage('');
    setObraImageSource('url');
    setObraFotos(null);
    setFotoTocada(false);
    setObraProgress(0);
    setShowModal(true);
  };

  const handleOpenEditModal = (obra) => {
    setIsEditing(true);
    setCurrentObra(obra);
    setObraTitle(obra.titulo || '');
    setObraStatus(obra.estado || 'En Planificación');
    setObraDescription(obra.descripcionCompleta || obra.descripcionCorta || '');
    setObraImage(esUrlRemota(obra.imageUrl) ? obra.imageUrl : '');
    setObraImageSource(imagenesDelPrincipal(obra) ? 'upload' : 'url');
    setObraFotos(null);
    setFotoTocada(false);
    setObraProgress(obra.progreso || 0);
    setShowModal(true);
  };

  const handleSaveObra = async (e) => {
    e.preventDefault();
    if (!obraTitle.trim() || !obraDescription.trim()) {
      toast.error("El título y la descripción son obligatorios");
      return;
    }

    setLoading(true);
    try {
      let docId = isEditing ? currentObra.id : doc(collection(db, "obras")).id;
      const descCorta = obraDescription.length > 90 ? obraDescription.substring(0, 87) + '...' : obraDescription;

      const newTimelineItem = {
        fecha: `${new Date().getDate()} ${new Date().toLocaleDateString('es-ES', { month: 'short' }).replace('.', '')}`,
        mensaje: isEditing ? "Información del proyecto actualizada." : "Inicio de obra con planificación registrada."
      };

      const existente = isEditing ? imagenesDelPrincipal(currentObra) : null;
      const decision = decidirImagenes({ existente, fotos: obraFotos, url: obraImage, tocado: fotoTocada });
      if (decision.error) { toast.error(decision.error); setLoading(false); return; }

      const obraData = {
        id: docId,
        titulo: obraTitle.trim(),
        descripcionCompleta: obraDescription.trim(),
        descripcionCorta: descCorta,
        estado: obraStatus,
        imageUrl: decision.url,
        progreso: Number(obraProgress),
        fechaActualizacion: "Hoy",
        timeline: isEditing ? (currentObra.timeline || [newTimelineItem]) : [newTimelineItem]
      };

      // Spec 022: la obra y sus imágenes (miniatura y completa con la misma versión) van en UN lote.
      await guardarDocumentoConImagenes({
        coleccion: 'obras', tipo: 'obras', id: docId, datos: obraData, modo: decision.modo, existente,
        fotos: obraFotos ? { mini: obraFotos.mini, completas: [obraFotos.completa] } : null,
      });
      if (!isEditing) {
        await notifyAllUsers(`¡Nuevo Proyecto de Obra! 🏗️`, `${obraTitle.trim()}`, "obra");
      }
      toast.success(isEditing ? "Proyecto actualizado correctamente" : "Proyecto registrado en Firestore");
      setShowModal(false);
      fetchObras();
    } catch (error) {
      console.error("Error saving project:", error);
      toast.error(error?.code === 'permission-denied' ? 'Las reglas del servidor no aceptaron la obra o su foto. No se guardó nada.' : (error?.message && !error.code ? error.message : "Error al guardar la obra"));
    } finally {
      setLoading(false);
    }
  };

  const handleOpenUpdateModal = (obra) => {
    setCurrentObra(obra);
    setTimelineMessage('');
    setTimelineProgress(obra.progreso || 0);
    setTimelineStatusChange('Mantener Estado Actual');
    setShowUpdateModal(true);
  };

  const handleSaveTimelineUpdate = async (e) => {
    e.preventDefault();
    if (!timelineMessage.trim()) {
      toast.error("El mensaje de avance es obligatorio");
      return;
    }

    setLoading(true);
    try {
      const docRef = doc(db, "obras", currentObra.id);
      const docSnap = await getDoc(docRef);
      if (!docSnap.exists()) {
        toast.error("La obra no existe en la base de datos");
        return;
      }

      const existingData = docSnap.data();
      const currentTimeline = existingData.timeline || [];

      const newUpdate = {
        fecha: `${new Date().getDate()} ${new Date().toLocaleDateString('es-ES', { month: 'short' }).replace('.', '')}`,
        mensaje: timelineMessage.trim()
      };

      const finalStatus = timelineStatusChange === 'Mantener Estado Actual' ? existingData.estado : timelineStatusChange;
      const updatedTimeline = [newUpdate, ...currentTimeline];

      const updates = {
        progreso: Number(timelineProgress),
        estado: finalStatus,
        fechaActualizacion: "Hace un momento",
        timeline: updatedTimeline
      };

      await updateDoc(docRef, updates);
      await notifyAllUsers(`¡Actualización de Obra! 🏗️`, `Avance en "${currentObra.titulo}": ${timelineMessage.trim()}`, "obra");
      toast.success("Avance añadido y guardado con éxito");
      setShowUpdateModal(false);
      fetchObras();
    } catch (error) {
      console.error("Error updating timeline:", error);
      toast.error("Error al registrar avance");
    } finally {
      setLoading(false);
    }
  };

  const handleDeleteObra = async (id) => {
    if (window.confirm("¿Estás seguro de eliminar este proyecto del plan de obras permanentemente?")) {
      setLoading(true);
      try {
        await borrarDocumentoConImagenes({ coleccion: 'obras', tipo: 'obras', id }); // la obra y sus imágenes, en un lote
        toast.success("Proyecto eliminado correctamente");
        fetchObras();
      } catch (error) {
        console.error("Error deleting work:", error);
        toast.error("Error al eliminar el proyecto");
      } finally {
        setLoading(false);
      }
    }
  };

  return (
    <div>
      <PageHeader
        title="Plan de obras"
        subtitle="Registra y actualiza el avance de los proyectos del pueblo en tiempo real."
        actions={<Button icon={Plus} onClick={handleOpenAddModal}>Nueva obra</Button>}
      />

      {loading && <p className="cell-empty" role="status">Sincronizando con Firestore...</p>}

      {!loading && (
        <Table caption="Proyectos de obra">
          <thead>
            <tr>
              <th scope="col">Título del proyecto</th>
              <th scope="col">Estado</th>
              <th scope="col">Progreso</th>
              <th scope="col">Acciones</th>
            </tr>
          </thead>
          <tbody>
            {obras.length === 0 ? (
              <tr>
                <td colSpan="4">
                  <EmptyState icon={HardHat} title="Todavía no hay obras" text="Registra el primer proyecto del pueblo con el botón «Nueva obra»." />
                </td>
              </tr>
            ) : (
              obras.map(obra => (
                <tr key={obra.id}>
                  <td className="cell-strong">{obra.titulo}</td>
                  <td><Badge tone={getStatusTone(obra.estado)}>{obra.estado}</Badge></td>
                  <td>
                    <div className="progress" role="progressbar" aria-label={`Avance de ${obra.titulo}`} aria-valuenow={Number(obra.progreso) || 0} aria-valuemin="0" aria-valuemax="100">
                      <div className="progress__bar" style={{ width: `${Math.min(100, Number(obra.progreso) || 0)}%` }} />
                    </div>
                    <span className="cell-strong">{obra.progreso}%</span>
                  </td>
                  <td>
                    <div className="row-actions">
                      <Button variant="text" icon={ListPlus} onClick={() => handleOpenUpdateModal(obra)} aria-label={`Añadir avance a ${obra.titulo}`}>Avance</Button>
                      <Button variant="text" icon={Edit2} onClick={() => handleOpenEditModal(obra)} aria-label={`Editar ${obra.titulo}`}>Editar</Button>
                      <Button variant="text" icon={Trash2} className="btn--text-danger" onClick={() => handleDeleteObra(obra.id)} aria-label={`Eliminar ${obra.titulo}`}>Eliminar</Button>
                    </div>
                  </td>
                </tr>
              ))
            )}
          </tbody>
        </Table>
      )}

      {/* Modal Nueva / Editar Obra */}
      {showModal && (
        <Modal
          title={isEditing ? 'Editar proyecto' : 'Registrar nuevo proyecto'}
          size="lg"
          onClose={() => setShowModal(false)}
          footer={
            <>
              <Button variant="secondary" onClick={() => setShowModal(false)}>Cancelar</Button>
              <Button type="submit" form="form-obra" icon={Save}>{isEditing ? 'Guardar cambios' : 'Registrar obra'}</Button>
            </>
          }
        >
          <form id="form-obra" onSubmit={handleSaveObra}>
            <Field label="Título de la obra">
              <input
                type="text"
                value={obraTitle}
                onChange={(e) => setObraTitle(e.target.value)}
                placeholder="Ej: Pavimentación de la calle principal"
                required
              />
            </Field>
            <Field label="Estado inicial">
              <select value={obraStatus} onChange={(e) => setObraStatus(e.target.value)}>
                <option value="En Planificación">En Planificación</option>
                <option value="En Ejecución">En Ejecución</option>
                <option value="Finalizado">Finalizado</option>
              </select>
            </Field>
            <Field label="Progreso inicial (%)">
              <input type="number" min="0" max="100" value={obraProgress} onChange={(e) => setObraProgress(e.target.value)} />
            </Field>
            <Field label="Descripción completa del proyecto">
              <textarea
                rows="4"
                value={obraDescription}
                onChange={(e) => setObraDescription(e.target.value)}
                placeholder="Detalles sobre las mejoras y beneficios..."
                required
              ></textarea>
            </Field>

            <fieldset className="form-group fieldset">
              <legend>Origen de la foto del proyecto</legend>
              <div className="radio-row">
                <label className="radio-option">
                  <input type="radio" name="obraImageSrc" checked={obraImageSource === 'url'} onChange={() => setObraImageSource('url')} />
                  <span>Enlace URL directo</span>
                </label>
                <label className="radio-option">
                  <input type="radio" name="obraImageSrc" checked={obraImageSource === 'upload'} onChange={() => setObraImageSource('upload')} />
                  <span>Subir foto del equipo (se comprime)</span>
                </label>
              </div>

              {obraImageSource === 'url' ? (
                <input
                  type="text"
                  aria-label="Enlace de la foto"
                  value={obraImage}
                  onChange={(e) => { setObraImage(e.target.value); setFotoTocada(true); }}
                  placeholder="https://..."
                />
              ) : (
                <div className="stack">
                  <input type="file" accept="image/*" aria-label="Elegir foto" onChange={handleImageUpload} />
                  {obraFotos && (
                    <p className="cell-success">✓ Foto cargada y optimizada.</p>
                  )}
                </div>
              )}
            </fieldset>

            {(obraFotos || (isEditing && imagenesDelPrincipal(currentObra) && !fotoTocada) || esUrlRemota(obraImage)) && (
              <div className="form-group">
                <p className="field-label">Vista previa de la imagen</p>
                {obraFotos
                  ? <img src={obraFotos.vista} alt="Vista previa de la foto de la obra" className="preview-img" />
                  : (isEditing && imagenesDelPrincipal(currentObra) && !fotoTocada)
                    ? <Miniatura coleccion="obras" id={currentObra.id} version={currentObra.imagenesVersion} alt="Foto actual de la obra" className="preview-img" />
                    : <img src={obraImage} alt="Vista previa de la foto de la obra" className="preview-img" />}
                <Button variant="text" onClick={() => { setObraFotos(null); setObraImage(''); setFotoTocada(true); }}>Quitar la foto</Button>
              </div>
            )}
          </form>
        </Modal>
      )}

      {/* Modal Agregar Actualización de Línea de Tiempo */}
      {showUpdateModal && (
        <Modal
          title={`Registrar avance: ${currentObra?.titulo}`}
          onClose={() => setShowUpdateModal(false)}
          footer={
            <>
              <Button variant="secondary" onClick={() => setShowUpdateModal(false)}>Cancelar</Button>
              <Button variant="warning" type="submit" form="form-avance">Guardar y notificar</Button>
            </>
          }
        >
          <form id="form-avance" onSubmit={handleSaveTimelineUpdate}>
            <p className="cell-muted modal-lead">
              Añadir un avance registrará el suceso en la línea de tiempo de la obra y cambiará el porcentaje del proyecto en la app.
            </p>
            <Field label="Mensaje de avance">
              <textarea
                rows="3"
                value={timelineMessage}
                onChange={(e) => setTimelineMessage(e.target.value)}
                placeholder="Ej: Se finalizó el vaciado de cemento en la cuadra 1..."
                required
              ></textarea>
            </Field>
            <Field label="Progreso de la obra (0-100%)">
              <input type="number" min="0" max="100" value={timelineProgress} onChange={(e) => setTimelineProgress(e.target.value)} required />
            </Field>
            <Field label="Cambiar estado de la obra">
              <select value={timelineStatusChange} onChange={(e) => setTimelineStatusChange(e.target.value)}>
                <option value="Mantener Estado Actual">Mantener estado actual</option>
                <option value="En Planificación">En Planificación</option>
                <option value="En Ejecución">En Ejecución</option>
                <option value="Finalizado">Finalizado</option>
              </select>
            </Field>
          </form>
        </Modal>
      )}
    </div>
  );
};

export default Obras;
