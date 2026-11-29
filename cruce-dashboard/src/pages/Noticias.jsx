import { useState, useEffect } from 'react';
import { useSearchParams } from 'react-router-dom';
import { indiceDatoDeHoy } from '../datoDelDia';
import { db } from '../firebase/config';
import { 
  collection, 
  getDocs, 
  doc, 
  setDoc, 
  getDoc,
  Timestamp 
} from 'firebase/firestore';
import { Plus, Edit2, Trash2, Newspaper, Lightbulb, Save, MapPin, Calendar } from 'lucide-react';
import { Badge, Button, Card, EmptyState, Field, Modal, PageHeader, Table } from '../components/ui';
import toast from 'react-hot-toast';
import Miniatura from '../imagenes/Miniatura';
import { prepararImagenes } from '../imagenes/comprimir';
import { decidirImagenes } from '../imagenes/plan';
import { esUrlRemota } from '../imagenes/contrato';
import { imagenesDelPrincipal } from '../imagenes/lectura';
import { borrarDocumentoConImagenes, guardarDocumentoConImagenes } from '../imagenes/repositorio';

const Noticias = () => {
  const [params] = useSearchParams();
  const [activeTab, setActiveTab] = useState(params.get('tab') === 'datos' ? 'datos' : 'noticias');
  const [noticias, setNoticias] = useState([]);
  const [loading, setLoading] = useState(false);
  const [showNewsModal, setShowNewsModal] = useState(false);
  
  // News Form States
  const [currentNews, setCurrentNews] = useState(null);
  const [newsTitle, setNewsTitle] = useState('');
  const [newsLocation, setNewsLocation] = useState('Cruce el Milagro');
  const [newsContent, setNewsContent] = useState('');
  const [newsImage, setNewsImage] = useState('');
  const [newsImageSource, setNewsImageSource] = useState('url'); // 'url' | 'upload'
  // Spec 022: la foto subida se guarda fuera del documento (miniatura + completa en `imagenes/*`).
  const [newsFotos, setNewsFotos] = useState(null); // { mini, completa, vista } si se eligió una foto nueva
  const [fotoTocada, setFotoTocada] = useState(false); // la persona cambió la foto o el enlace

  // AppConfig / Home States (Datos del Día)
  const [datosEducativos, setDatosEducativos] = useState([]);
  const [showFactModal, setShowFactModal] = useState(false);
  const [currentFactIndex, setCurrentFactIndex] = useState(-1);
  const [factText, setFactText] = useState('');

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

  // --- FIRESTORE NEWS METHODS ---
  const fetchNoticias = async () => {
    setLoading(true);
    try {
      const querySnapshot = await getDocs(collection(db, "noticias"));
      const list = [];
      querySnapshot.forEach((doc) => {
        list.push({ id: doc.id, ...doc.data() });
      });
      // Sort descending by date
      list.sort((a, b) => {
        const t1 = a.fechaPublicacion?.seconds || 0;
        const t2 = b.fechaPublicacion?.seconds || 0;
        return t2 - t1;
      });
      setNoticias(list);
    } catch (error) {
      console.error("Error fetching news:", error);
      toast.error("Error al cargar noticias de Firestore");
    } finally {
      setLoading(false);
    }
  };

  const handleNewsImageChange = async (e) => {
    const file = e.target.files[0];
    if (!file) return;
    try {
      const { mini, completa } = await prepararImagenes(file);
      setNewsFotos({ mini, completa, vista: `data:image/jpeg;base64,${completa}` });
      setFotoTocada(true);
      toast.success(`Foto preparada (${Math.round(completa.length / 1024)} KB; la miniatura pesa ${Math.round(mini.length / 1024)} KB)`);
    } catch (error) {
      toast.error(error.message);
    }
  };

  const handleOpenNewsModal = (news = null) => {
    if (news) {
      setCurrentNews(news);
      setNewsTitle(news.titulo || '');
      setNewsLocation(news.ubicacion || 'Cruce el Milagro');
      setNewsContent(news.contenido || '');
      setNewsImage(esUrlRemota(news.imagenUrl) ? news.imagenUrl : '');
      setNewsImageSource(imagenesDelPrincipal(news) ? 'upload' : 'url');
    } else {
      setCurrentNews(null);
      setNewsTitle('');
      setNewsLocation('Cruce el Milagro');
      setNewsContent('');
      setNewsImage('');
      setNewsImageSource('url');
    }
    setNewsFotos(null);
    setFotoTocada(false);
    setShowNewsModal(true);
  };

  const handleSaveNews = async (e) => {
    e.preventDefault();
    if (!newsTitle.trim() || !newsContent.trim()) {
      toast.error("El título y el contenido son requeridos");
      return;
    }

    setLoading(true);
    try {
      const docId = currentNews ? currentNews.id : doc(collection(db, "noticias")).id;

      const existente = currentNews ? imagenesDelPrincipal(currentNews) : null;
      const decision = decidirImagenes({ existente, fotos: newsFotos, url: newsImage, tocado: fotoTocada });
      if (decision.error) { toast.error(decision.error); setLoading(false); return; }
      const newsData = {
        idNoticia: docId,
        titulo: newsTitle.trim(),
        contenido: newsContent.trim(),
        ubicacion: newsLocation,
        imagenUrl: decision.url,
        fechaPublicacion: currentNews?.fechaPublicacion || Timestamp.now()
      };

      // Spec 022: el documento y sus imágenes (miniatura y completa con la misma versión) van en UN lote.
      await guardarDocumentoConImagenes({
        coleccion: 'noticias', tipo: 'noticias', id: docId, datos: newsData, modo: decision.modo, existente,
        fotos: newsFotos ? { mini: newsFotos.mini, completas: [newsFotos.completa] } : null,
      });
      if (!currentNews) {
        await notifyAllUsers(`¡Nueva Noticia Local! 📰`, `${newsTitle.trim()}`, "comunidad");
      }
      toast.success(currentNews ? "Noticia actualizada" : "Noticia publicada con éxito");
      setShowNewsModal(false);
      fetchNoticias();
    } catch (error) {
      console.error("Error saving news:", error);
      toast.error(error?.code === 'permission-denied' ? 'Las reglas del servidor no aceptaron la noticia o su foto. No se guardó nada.' : (error?.message && !error.code ? error.message : "Error al guardar la noticia"));
    } finally {
      setLoading(false);
    }
  };

  const handleDeleteNews = async (id) => {
    if (window.confirm("¿Seguro que deseas eliminar esta noticia permanentemente de la app?")) {
      setLoading(true);
      try {
        await borrarDocumentoConImagenes({ coleccion: 'noticias', tipo: 'noticias', id }); // la noticia y sus imágenes, en un lote
        toast.success("Noticia eliminada correctamente");
        fetchNoticias();
      } catch (error) {
        console.error("Error deleting news:", error);
        toast.error("Error al eliminar la noticia");
      } finally {
        setLoading(false);
      }
    }
  };

  // --- FIRESTORE APPCONFIG/HOME METHODS ---
  const fetchHomeConfig = async () => {
    try {
      const docSnap = await getDoc(doc(db, "appConfig", "home"));
      if (docSnap.exists()) {
        const data = docSnap.data();
        setDatosEducativos(data.datosEducativos || []);
      }
    } catch (error) {
      console.error("Error fetching home config:", error);
      toast.error("Error al cargar la configuración de inicio");
    }
  };

  const handleOpenFactModal = (index = -1) => {
    setCurrentFactIndex(index);
    if (index >= 0) {
      setFactText(datosEducativos[index]);
    } else {
      setFactText('');
    }
    setShowFactModal(true);
  };

  const handleSaveFact = async (e) => {
    e.preventDefault();
    if (!factText.trim()) {
      toast.error("El texto del dato no puede estar vacío");
      return;
    }

    const updatedFacts = [...datosEducativos];
    if (currentFactIndex >= 0) {
      updatedFacts[currentFactIndex] = factText.trim();
    } else {
      updatedFacts.push(factText.trim());
    }

    try {
      const homeRef = doc(db, "appConfig", "home");
      await setDoc(homeRef, {
        datosEducativos: updatedFacts
      }, { merge: true });
      setDatosEducativos(updatedFacts);
      toast.success(currentFactIndex >= 0 ? "Dato actualizado" : "Dato educativo agregado");
      setShowFactModal(false);
    } catch (error) {
      console.error("Error saving fact:", error);
      toast.error("Error al guardar el dato educativo");
    }
  };

  const handleDeleteFact = async (index) => {
    if (window.confirm("¿Seguro que deseas eliminar este dato educativo? La rotación se ajustará automáticamente.")) {
      const updatedFacts = datosEducativos.filter((_, i) => i !== index);
      try {
        const homeRef = doc(db, "appConfig", "home");
        await setDoc(homeRef, {
          datosEducativos: updatedFacts
        }, { merge: true });
        setDatosEducativos(updatedFacts);
        toast.success("Dato educativo eliminado correctamente");
      } catch (error) {
        console.error("Error deleting fact:", error);
        toast.error("Error al eliminar el dato educativo");
      }
    }
  };

  useEffect(() => {
    fetchNoticias();
    fetchHomeConfig();
  }, []);

  const indiceHoy = indiceDatoDeHoy(datosEducativos.length);

  const formatDate = (timestamp) => {
    if (!timestamp) return 'Reciente';
    const date = timestamp.toDate ? timestamp.toDate() : new Date(timestamp);
    return date.toLocaleDateString('es-ES', {
      day: '2-digit',
      month: '2-digit',
      year: 'numeric',
      hour: '2-digit',
      minute: '2-digit'
    });
  };

  return (
    <div>
      <PageHeader
        title="Noticias e Inicio"
        subtitle="Publica las noticias del pueblo y administra los datos del día que ven los vecinos en la app."
        actions={activeTab === 'noticias' && <Button icon={Plus} onClick={() => handleOpenNewsModal()}>Nueva noticia</Button>}
      />

      <div className="tabs-container" role="tablist" aria-label="Secciones de Inicio">
        <button role="tab" aria-selected={activeTab === 'noticias'} className={`tab-btn tab-btn--icon ${activeTab === 'noticias' ? 'active' : ''}`} onClick={() => setActiveTab('noticias')}>
          <Newspaper size={18} aria-hidden="true" />
          <span>Noticias locales</span>
        </button>
        <button role="tab" aria-selected={activeTab === 'datos'} className={`tab-btn tab-btn--icon ${activeTab === 'datos' ? 'active' : ''}`} onClick={() => setActiveTab('datos')}>
          <Lightbulb size={18} aria-hidden="true" />
          <span>Datos del día</span>
        </button>
      </div>

      {loading && <p className="cell-empty" role="status">Procesando con Firestore...</p>}

      {/* --- NOTICIAS TAB --- */}
      {activeTab === 'noticias' && !loading && (
        <Table caption="Noticias locales publicadas">
          <thead>
            <tr>
              <th scope="col">Detalle</th>
              <th scope="col">Ubicación</th>
              <th scope="col">Fecha de publicación</th>
              <th scope="col">Acciones</th>
            </tr>
          </thead>
          <tbody>
            {noticias.length === 0 ? (
              <tr>
                <td colSpan="4">
                  <EmptyState icon={Newspaper} title="Todavía no hay noticias" text="Publica la primera noticia local con el botón «Nueva noticia»." />
                </td>
              </tr>
            ) : (
              noticias.map((item) => (
                <tr key={item.id}>
                  <td>
                    <div className="cell-inline">
                      {item.imagenesVersion ? (
                        <Miniatura coleccion="noticias" id={item.id} version={item.imagenesVersion} alt="" className="thumb" />
                      ) : esUrlRemota(item.imagenUrl) ? (
                        <img src={item.imagenUrl} alt="" className="thumb" />
                      ) : (
                        <div className="thumb thumb--empty" aria-hidden="true"><Newspaper size={20} /></div>
                      )}
                      <div>
                        <p className="cell-strong">{item.titulo}</p>
                        <p className="cell-muted clamp-1">{item.contenido ? item.contenido.substring(0, 75) + '...' : ''}</p>
                      </div>
                    </div>
                  </td>
                  <td>
                    <div className="cell-inline cell-muted">
                      <MapPin size={16} aria-hidden="true" />
                      <span>{item.ubicacion}</span>
                    </div>
                  </td>
                  <td>
                    <div className="cell-inline cell-muted">
                      <Calendar size={16} aria-hidden="true" />
                      <span>{formatDate(item.fechaPublicacion)}</span>
                    </div>
                  </td>
                  <td>
                    <div className="row-actions">
                      <Button variant="text" icon={Edit2} onClick={() => handleOpenNewsModal(item)} aria-label={`Editar la noticia ${item.titulo}`}>Editar</Button>
                      <Button variant="text" icon={Trash2} className="btn--text-danger" onClick={() => handleDeleteNews(item.id)} aria-label={`Eliminar la noticia ${item.titulo}`}>Eliminar</Button>
                    </div>
                  </td>
                </tr>
              ))
            )}
          </tbody>
        </Table>
      )}

      {/* --- DATOS DEL DIA TAB --- */}
      {activeTab === 'datos' && (
        <div className="stack stack--lg">

          {/* Datos educativos */}
          <Card
            title={<span className="cell-inline"><Lightbulb size={20} className="text-warning" aria-hidden="true" /> Datos educativos y curiosidades</span>}
            actions={<Button icon={Plus} onClick={() => handleOpenFactModal()}>Agregar dato</Button>}
          >
            <p className="cell-muted modal-lead">
              Todos los vecinos ven el mismo dato cada día: la app avanza por esta lista, en este orden, un dato por día.
              Agregar o quitar datos no envía avisos y puede cambiar el dato de hoy.
              (La frase de bienvenida ya no aparece en la app, por eso se retiró de aquí.)
            </p>

            <Table caption="Datos educativos del día" className="table-container--flat">
              <thead>
                <tr>
                  <th scope="col" className="col-narrow col-center">Día n.º</th>
                  <th scope="col">Dato del día</th>
                  <th scope="col" className="col-actions">Acciones</th>
                </tr>
              </thead>
              <tbody>
                {datosEducativos.length === 0 ? (
                  <tr>
                    <td colSpan="3">
                      <EmptyState icon={Lightbulb} title="No hay datos educativos" text="Agrega datos informativos para los vecinos del Cruce." />
                    </td>
                  </tr>
                ) : (
                  datosEducativos.map((fact, index) => (
                    <tr key={index}>
                      <td className="col-center cell-strong">{index + 1}</td>
                      <td>{fact}{index === indiceHoy && <> <Badge tone="success">En la app hoy</Badge></>}</td>
                      <td>
                        <div className="row-actions row-actions--end">
                          <Button variant="text" icon={Edit2} onClick={() => handleOpenFactModal(index)} aria-label={`Editar el dato del día ${index + 1}`}>Editar</Button>
                          <Button variant="text" icon={Trash2} className="btn--text-danger" onClick={() => handleDeleteFact(index)} aria-label={`Eliminar el dato del día ${index + 1}`}>Eliminar</Button>
                        </div>
                      </td>
                    </tr>
                  ))
                )}
              </tbody>
            </Table>
          </Card>
        </div>
      )}

      {/* --- NEWS DETAIL MODAL --- */}
      {showNewsModal && (
        <Modal
          title={currentNews ? 'Editar noticia' : 'Nueva noticia local'}
          size="lg"
          onClose={() => setShowNewsModal(false)}
          footer={
            <>
              <Button variant="secondary" onClick={() => setShowNewsModal(false)}>Cancelar</Button>
              <Button type="submit" form="form-noticia" icon={Save}>{currentNews ? 'Guardar cambios' : 'Publicar noticia'}</Button>
            </>
          }
        >
          <form id="form-noticia" onSubmit={handleSaveNews}>
            <Field label="Título de la noticia">
              <input
                type="text"
                value={newsTitle}
                onChange={(e) => setNewsTitle(e.target.value)}
                placeholder="Ej: Inauguración de nuevas pistas en Pacasmayo"
                required
              />
            </Field>

            <Field label="Ubicación">
              <select value={newsLocation} onChange={(e) => setNewsLocation(e.target.value)}>
                <option value="Cruce el Milagro">Cruce el Milagro</option>
                <option value="Pacasmayo">Pacasmayo</option>
                <option value="San Pedro de Lloc">San Pedro de Lloc</option>
              </select>
            </Field>

            <Field label="Contenido completo de la noticia">
              <textarea
                rows="6"
                value={newsContent}
                onChange={(e) => setNewsContent(e.target.value)}
                placeholder="Cuenta todo lo sucedido aquí..."
                required
              ></textarea>
            </Field>

            <fieldset className="form-group fieldset">
              <legend>Origen de la foto de portada</legend>
              <div className="radio-row">
                <label className="radio-option">
                  <input type="radio" name="imageSrc" checked={newsImageSource === 'url'} onChange={() => setNewsImageSource('url')} />
                  <span>Enlace URL directo</span>
                </label>
                <label className="radio-option">
                  <input type="radio" name="imageSrc" checked={newsImageSource === 'upload'} onChange={() => setNewsImageSource('upload')} />
                  <span>Subir foto del equipo (se comprime)</span>
                </label>
              </div>

              {newsImageSource === 'url' ? (
                <input
                  type="text"
                  aria-label="Enlace de la foto de portada"
                  value={newsImage}
                  onChange={(e) => { setNewsImage(e.target.value); setFotoTocada(true); }}
                  placeholder="https://..."
                />
              ) : (
                <div className="stack">
                  <input type="file" accept="image/*" aria-label="Elegir foto de portada" onChange={handleNewsImageChange} />
                  {newsFotos && <p className="cell-success">✓ Foto lista para guardar.</p>}
                </div>
              )}
            </fieldset>

            {(newsFotos || (currentNews && imagenesDelPrincipal(currentNews) && !fotoTocada) || esUrlRemota(newsImage)) && (
              <div className="form-group">
                <p className="field-label">Vista previa de la portada</p>
                {newsFotos
                  ? <img src={newsFotos.vista} alt="Vista previa de la portada de la noticia" className="preview-img" />
                  : (currentNews && imagenesDelPrincipal(currentNews) && !fotoTocada)
                    ? <Miniatura coleccion="noticias" id={currentNews.id} version={currentNews.imagenesVersion} alt="Portada actual de la noticia" className="preview-img" />
                    : <img src={newsImage} alt="Vista previa de la portada de la noticia" className="preview-img" />}
                <Button variant="text" onClick={() => { setNewsFotos(null); setNewsImage(''); setFotoTocada(true); }}>Quitar la foto</Button>
              </div>
            )}
          </form>
        </Modal>
      )}

      {/* --- FACT DETAIL MODAL --- */}
      {showFactModal && (
        <Modal
          title={currentFactIndex >= 0 ? 'Editar dato del día' : 'Nuevo dato educativo'}
          onClose={() => setShowFactModal(false)}
          footer={
            <>
              <Button variant="secondary" onClick={() => setShowFactModal(false)}>Cancelar</Button>
              <Button type="submit" form="form-dato" icon={Save}>Guardar dato</Button>
            </>
          }
        >
          <form id="form-dato" onSubmit={handleSaveFact}>
            <Field label="Contenido del dato del día">
              <textarea
                rows="4"
                value={factText}
                onChange={(e) => setFactText(e.target.value)}
                placeholder="Ej: ¿Sabías que Pacasmayo tiene una de las playas más famosas para practicar windsurf?"
                required
              ></textarea>
            </Field>
          </form>
        </Modal>
      )}
    </div>
  );
};

export default Noticias;
