import { useState, useEffect } from 'react';
import { Trash2, Star, Eye, AlertTriangle, MessageSquare } from 'lucide-react';
import { Badge, Bento, Button, EmptyState, Modal, PageHeader, Table, Tile } from '../components/ui';
import toast from 'react-hot-toast';
import { db } from '../firebase/config';
import { collection, onSnapshot, doc, updateDoc } from 'firebase/firestore';
import { borrarDocumentoAuditado } from '../auditoria/repositorio';
import Miniatura from '../imagenes/Miniatura';
import { esUrlRemota } from '../imagenes/contrato';
import { imagenesDelPrincipal } from '../imagenes/lectura';

const Comunidad = () => {
  const [posts, setPosts] = useState([]);
  const [usersMap, setUsersMap] = useState({});
  const [selectedPost, setSelectedPost] = useState(null);
  const [loading, setLoading] = useState(true);

  // Listen to users for name mapping
  useEffect(() => {
    const unsubscribeUsers = onSnapshot(collection(db, 'users'), (snapshot) => {
      const map = {};
      snapshot.forEach(doc => {
        map[doc.id] = doc.data().nombre || 'Vecino';
      });
      setUsersMap(map);
    }, (error) => {
      console.error("Error loading users:", error);
    });
    return () => unsubscribeUsers();
  }, []);

  // Listen to publications in real-time
  useEffect(() => {
    const unsubscribePosts = onSnapshot(collection(db, 'publicaciones'), (snapshot) => {
      const postsList = snapshot.docs.map(doc => {
        const data = doc.data();
        return {
          id: doc.id,
          ...data
        };
      });

      // Sort by fecha descending
      postsList.sort((a, b) => {
        const timeA = a.fecha?.toDate?.()?.getTime() || 0;
        const timeB = b.fecha?.toDate?.()?.getTime() || 0;
        return timeB - timeA;
      });

      setPosts(postsList);
      setLoading(false);
    }, (error) => {
      console.error("Error loading publications:", error);
      toast.error("Error al cargar publicaciones en tiempo real");
      setLoading(false);
    });

    return () => unsubscribePosts();
  }, []);

  const toggleDestacado = async (id, currentDestacado) => {
    try {
      const postRef = doc(db, 'publicaciones', id);
      await updateDoc(postRef, { destacado: !currentDestacado });
      toast.success("Estado destacado actualizado");
    } catch (error) {
      console.error("Error updating destacado:", error);
      toast.error("Error al actualizar destacado");
    }
  };

  const handleDelete = async (id) => {
    if (window.confirm("¿Seguro que deseas eliminar esta publicación permanentemente?")) {
      try {
        // Spec 030: transacción con su entrada `contenido_borrado` (el vecino afectado sale de `uidAutor`).
        await borrarDocumentoAuditado({ coleccion: 'publicaciones', id, campoUid: 'uidAutor', que: 'publicación de la comunidad', tipoImagenes: 'publicaciones' });
        toast.success("Post eliminado por moderación");
        setSelectedPost(null);
      } catch (error) {
        console.error("Error deleting post:", error);
        toast.error(error?.code === 'permission-denied' ? 'Tu cuenta no puede borrar esta publicación, o las reglas todavía no lo permiten. No se borró nada.' : 'Error al eliminar la publicación');
      }
    }
  };

  const getStatusTone = (tipo) => {
    switch(tipo) {
      case 'Queja': return 'error';
      case 'Sugerencia': return 'success';
      case 'Reclamo': return 'warning';
      default: return 'neutral';
    }
  };

  const getAutorName = (post) => {
    if (post.esAnonimo) return 'Anónimo';
    return usersMap[post.uidAutor] || 'Vecino';
  };

  const formatFecha = (timestamp) => {
    if (!timestamp) return 'Reciente';
    const date = timestamp.toDate?.() || new Date(timestamp);
    const diff = Date.now() - date.getTime();
    const minutes = Math.floor(diff / (60 * 1000));
    const hours = Math.floor(minutes / 60);
    const days = Math.floor(hours / 24);

    if (minutes < 1) return 'Hace un momento';
    if (minutes < 60) return `Hace ${minutes} min`;
    if (hours < 24) return `Hace ${hours} horas`;
    return `Hace ${days} días`;
  };

  // Compute metrics dynamically from real publications
  const countQuejas = posts.filter(p => p.tipo === 'Queja').length;
  const countSugerencias = posts.filter(p => p.tipo === 'Sugerencia').length;
  const countReclamos = posts.filter(p => p.tipo === 'Reclamo').length;
  const totalReportados = posts.filter(p => (p.reportes || 0) > 0).length;

  return (
    <div>
      <PageHeader
        title="Moderación de la comunidad"
        subtitle="Supervisa el muro de los vecinos y mantén un ambiente sano en tiempo real."
      />

      <Bento aria-label="Resumen del muro">
        <Tile variant="dato" span={3} value={countQuejas} title="Quejas activas" />
        <Tile variant="dato" span={3} value={countSugerencias} title="Sugerencias" />
        <Tile variant="dato" span={3} value={countReclamos} title="Reclamos" />
        <Tile
          variant="dato" span={3} value={totalReportados} title="Publicaciones reportadas"
          className={totalReportados > 0 ? 'tile--alert' : ''}
        />
      </Bento>

      {loading ? (
        <p className="cell-empty" role="status">Cargando publicaciones...</p>
      ) : posts.length === 0 ? (
        <div className="card">
          <EmptyState icon={MessageSquare} title="El muro está tranquilo" text="Todavía no hay publicaciones de los vecinos." />
        </div>
      ) : (
        <Table caption="Publicaciones del muro comunitario">
          <thead>
            <tr>
              <th scope="col">Autor</th>
              <th scope="col">Tipo</th>
              <th scope="col">Contenido</th>
              <th scope="col">Fecha</th>
              <th scope="col">Acciones</th>
            </tr>
          </thead>
          <tbody>
            {posts.map(p => (
              <tr key={p.id}>
                <td className="cell-strong">
                  <div className="cell-inline">
                    <span>{getAutorName(p)}</span>
                    {(p.reportes || 0) > 0 && (
                      <Badge tone="error"><AlertTriangle size={12} aria-hidden="true" /> {p.reportes} {p.reportes === 1 ? 'reporte' : 'reportes'}</Badge>
                    )}
                  </div>
                </td>
                <td><Badge tone={getStatusTone(p.tipo)}>{p.tipo || 'Post'}</Badge></td>
                <td>{(p.contenido || '').substring(0, 45)}{p.contenido?.length > 45 ? '...' : ''}</td>
                <td>{formatFecha(p.fecha)}</td>
                <td>
                  <div className="row-actions">
                    <Button
                      variant="text" icon={Star} aria-pressed={!!p.destacado}
                      className={p.destacado ? 'btn--starred' : ''}
                      onClick={() => toggleDestacado(p.id, p.destacado)}
                    >
                      {p.destacado ? 'Quitar destacado' : 'Destacar'}
                    </Button>
                    <Button variant="text" icon={Eye} onClick={() => setSelectedPost(p)}>Ver</Button>
                    <Button variant="text" icon={Trash2} className="btn--text-danger" onClick={() => handleDelete(p.id)}>Eliminar</Button>
                  </div>
                </td>
              </tr>
            ))}
          </tbody>
        </Table>
      )}

      {selectedPost && (
        <Modal
          title="Detalle de la publicación"
          onClose={() => setSelectedPost(null)}
          footer={
            <>
              <Button variant="secondary" onClick={() => setSelectedPost(null)}>Cerrar</Button>
              <Button variant="danger" icon={Trash2} onClick={() => handleDelete(selectedPost.id)}>Eliminar contenido</Button>
            </>
          }
        >
          <div className="cell-inline modal-lead">
            <Badge tone={getStatusTone(selectedPost.tipo)}>{selectedPost.tipo || 'Post'}</Badge>
            {(selectedPost.reportes || 0) > 0 && (
              <Badge tone="error"><AlertTriangle size={12} aria-hidden="true" /> {selectedPost.reportes} reportes de la comunidad</Badge>
            )}
            {selectedPost.destacado && <Badge tone="accent"><Star size={12} aria-hidden="true" /> Destacado</Badge>}
            <span className="cell-muted">{formatFecha(selectedPost.fecha)}</span>
          </div>
          <div className="post-detail">
            <p className="cell-strong">Por: {getAutorName(selectedPost)}</p>
            <p className="post-detail__text">{selectedPost.contenido}</p>
            {/* Spec 022: las fotos están en `imagenes/1…n` de la publicación; se leen al abrir el detalle (con la caché de sesión). */}
            {imagenesDelPrincipal(selectedPost) && Array.from({ length: imagenesDelPrincipal(selectedPost).numImagenes }, (_, i) => String(i + 1)).map((n) => (
              <div className="post-detail__image" key={n}>
                <Miniatura coleccion="publicaciones" id={selectedPost.id} version={selectedPost.imagenesVersion} imagenId={n} alt={`Imagen ${n} adjunta a la publicación`} className="" />
              </div>
            ))}
            {!imagenesDelPrincipal(selectedPost) && esUrlRemota(selectedPost.imagenUrl) && (
              <div className="post-detail__image">
                <img src={selectedPost.imagenUrl} alt="Imagen adjunta a la publicación" />
              </div>
            )}
          </div>
        </Modal>
      )}
    </div>
  );
};

export default Comunidad;
