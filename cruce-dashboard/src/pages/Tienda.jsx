import { useState, useEffect } from 'react';
import { Eye, Check, X, Store, Trash2, Edit2, Plus } from 'lucide-react';
import { Badge, Button, EmptyState, Field, Modal, PageHeader, Table } from '../components/ui';
import PromoFields from './tienda/PromoFields';
import { aprobarSolicitudVerificada, leerDatosPrivados, mensajeDeEscritura, rechazarSolicitudVendedor } from '../privado/repositorio';
import ModalSolicitudVendedor from './tienda/ModalSolicitudVendedor';
import { borrarDocumentoAuditado } from '../auditoria/repositorio';
import { darDeBajaVendedor } from '../usuarios/repositorio';
import { darRegaloDeBienvenida, mensajeDeError, mensajeRegalo, vencimientoCopiadoDe } from '../membresia/repositorio';
import toast from 'react-hot-toast';
import Miniatura from '../imagenes/Miniatura';
import { prepararDesdeBase64, prepararImagenes } from '../imagenes/comprimir';
import { esUrlRemota } from '../imagenes/contrato';
import { imagenesDelPrincipal } from '../imagenes/lectura';
import { actualizarDocumentoConImagenes, borrarDocumentoConImagenes, crearDocumentoConImagenes } from '../imagenes/repositorio';
import { db } from '../firebase/config';
import { 
  collection, 
  getDocs, 
  doc, 
  updateDoc, 
  setDoc
} from 'firebase/firestore';

const Tienda = () => {
  const [activeTab, setActiveTab] = useState('solicitudes');
  const [solicitudes, setSolicitudes] = useState([]);
  const [productos, setProductos] = useState([]);
  const [tiendas, setTiendas] = useState([]);
  const [promociones, setPromociones] = useState([]);
  const [adRequests, setAdRequests] = useState([]);
  const [publishedAds, setPublishedAds] = useState([]);
  const [selectedAd, setSelectedAd] = useState(null);
  // Edición de anuncio publicado
  const [editingAd, setEditingAd] = useState(null);
  const [editAdDuracion, setEditAdDuracion] = useState('keep');
  const [editAdPrioridad, setEditAdPrioridad] = useState(1);
  const [editAdRutaTipo, setEditAdRutaTipo] = useState('ninguno');
  const [editAdRutaValor, setEditAdRutaValor] = useState('');
  // Spec 022: foto nueva ya preparada ({ mini, completa, vista }) o null.
  const [editAdImage, setEditAdImage] = useState(null);
  const [selectedItem, setSelectedItem] = useState(null);
  const [confirmandoVendedor, setConfirmandoVendedor] = useState(null); // solicitud de vendedor que se está por aprobar
  const [aprobando, setAprobando] = useState(false);
  const [editingTienda, setEditingTienda] = useState(null);
  const [newStoreName, setNewStoreName] = useState('');
  
  // States for adding dynamic promotions
  const [promoImage, setPromoImage] = useState(null);
  const [promoType, setPromoType] = useState('ninguno');
  const [promoTargetId, setPromoTargetId] = useState('');
  const [promoTargetNombre, setPromoTargetNombre] = useState('');
  const [promoPriority, setPromoPriority] = useState(1);
  const [promoDuration, setPromoDuration] = useState('ilimitado');
  const [showAddPromo, setShowAddPromo] = useState(false);
  const [loading, setLoading] = useState(false);

  // States for editing promotions
  const [editingPromo, setEditingPromo] = useState(null);
  const [editPromoPriority, setEditPromoPriority] = useState(1);
  const [editPromoDuration, setEditPromoDuration] = useState('keep');
  const [editPromoType, setEditPromoType] = useState('ninguno');
  const [editPromoTargetId, setEditPromoTargetId] = useState('');
  const [editPromoTargetNombre, setEditPromoTargetNombre] = useState('');
  const [editPromoImage, setEditPromoImage] = useState(null);

  const fetchPublishedAds = async () => {
    try {
      const querySnapshot = await getDocs(collection(db, "publicidad"));
      const list = [];
      querySnapshot.forEach((d) => list.push({ id: d.id, ...d.data() }));
      list.sort((a, b) => (b.timestamp || 0) - (a.timestamp || 0));
      setPublishedAds(list);
    } catch (error) {
      console.error("Error fetching publicidad:", error);
    }
  };

  // Tiempo restante de un anuncio publicado.
  const tiempoRestante = (ad) => {
    if (!ad.fechaExpiracion) return "Ilimitado";
    const ms = ad.fechaExpiracion - Date.now();
    if (ms <= 0) return "Expirado";
    const dias = Math.floor(ms / (24 * 60 * 60 * 1000));
    if (dias >= 1) return `${dias} día(s)`;
    const horas = Math.floor(ms / (60 * 60 * 1000));
    return `${horas} hora(s)`;
  };

  const fechaCaducidad = (ad) => {
    if (!ad.fechaExpiracion) return "Sin vencimiento";
    return new Date(ad.fechaExpiracion).toLocaleDateString();
  };

  const togglePublishedAd = async (id, current) => {
    const ad = publishedAds.find(a => a.id === id);
    try {
      await updateDoc(doc(db, "publicidad", id), { activo: !current });
      setPublishedAds(publishedAds.map(a => a.id === id ? { ...a, activo: !current } : a));
      if (ad?.solicitudId) {
        const nuevoEstado = !current ? "publicado" : "pausado";
        await updateDoc(doc(db, "solicitudes_publicidad", ad.solicitudId), { estado: nuevoEstado });
        setAdRequests(adRequests.map(r => r.id === ad.solicitudId ? { ...r, estado: nuevoEstado } : r));
      }
    } catch (e) { toast.error("Error: " + e.message); }
  };

  const openEditAd = (ad) => {
    setEditingAd(ad);
    setEditAdDuracion('keep');
    setEditAdPrioridad(ad.prioridad || 1);
    setEditAdRutaTipo(ad.rutaTipo || 'ninguno');
    setEditAdRutaValor(ad.rutaValor || '');
    setEditAdImage(null);
  };

  // Prepara la miniatura y la imagen completa de la foto elegida (spec 022) y la deja en `poner` con su vista previa.
  const elegirFoto = async (e, poner) => {
    const file = e.target.files[0];
    if (!file) return;
    try {
      const { mini, completa } = await prepararImagenes(file);
      poner({ mini, completa, vista: `data:image/jpeg;base64,${completa}` });
    } catch (error) {
      toast.error(error.message);
    }
  };
  const handleEditAdImageChange = (e) => elegirFoto(e, setEditAdImage);

  // Imagen que se muestra de un anuncio o banner: las de la spec 022 (subdocumentos) o, si es antiguo, la URL / el base64 del propio documento.
  const imagenDeLista = (coleccion, item, campo, clase, imagenId = 'mini') => {
    if (item.imagenesVersion) return <Miniatura coleccion={coleccion} id={item.id} version={item.imagenesVersion} imagenId={imagenId} alt="" className={clase} />;
    if (esUrlRemota(item[campo])) return <img src={item[campo]} alt="" className={clase} />;
    if (item[campo]) return <img src={imgSrc(item[campo])} alt="" className={clase} />;
    return null;
  };

  const handleUpdatePublishedAd = async (e) => {
    e.preventDefault();
    if (!editingAd) return;
    try {
      const update = {
        prioridad: parseInt(editAdPrioridad) || 1,
        rutaTipo: editAdRutaTipo,
        rutaValor: editAdRutaValor.trim()
      };
      if (editAdDuracion !== 'keep') {
        if (editAdDuracion === 'ilimitado') {
          update.fechaExpiracion = 0;
          update.duracionDias = 0;
        } else {
          const dias = parseInt(editAdDuracion);
          update.duracionDias = dias;
          update.fechaExpiracion = Date.now() + dias * 24 * 60 * 60 * 1000;
        }
      }
      if (editAdImage) {
        // Foto nueva: el anuncio y sus imágenes se actualizan en UN lote (spec 022).
        await actualizarDocumentoConImagenes({
          coleccion: 'publicidad', tipo: 'publicidad', id: editingAd.id, cambios: update,
          fotos: { mini: editAdImage.mini, completas: [editAdImage.completa] }, actual: editingAd, existente: imagenesDelPrincipal(editingAd),
        });
        fetchPublishedAds();
      } else {
        await updateDoc(doc(db, "publicidad", editingAd.id), update);
        setPublishedAds(publishedAds.map(a => a.id === editingAd.id ? { ...a, ...update } : a));
      }
      setEditingAd(null);
      toast.success("Anuncio actualizado.");
    } catch (err) {
      toast.error("Error al actualizar: " + err.message);
    }
  };

  const deletePublishedAd = async (id) => {
    if (!window.confirm("¿Quitar este anuncio de la tienda?")) return;
    const ad = publishedAds.find(a => a.id === id);
    try {
      await borrarDocumentoConImagenes({ coleccion: 'publicidad', tipo: 'publicidad', id }); // el anuncio y sus imágenes, en un lote
      setPublishedAds(publishedAds.filter(a => a.id !== id));
      if (ad?.solicitudId) {
        await updateDoc(doc(db, "solicitudes_publicidad", ad.solicitudId), { estado: "finalizado" });
        setAdRequests(adRequests.map(r => r.id === ad.solicitudId ? { ...r, estado: "finalizado" } : r));
        notifySeller(ad.uidVendedor, "Publicidad finalizada", "Tu anuncio fue retirado de la tienda.");
      }
      toast.success("Anuncio eliminado.");
    } catch (e) { toast.error("Error: " + e.message); }
  };

  const fetchAdRequests = async () => {
    try {
      const querySnapshot = await getDocs(collection(db, "solicitudes_publicidad"));
      const list = [];
      querySnapshot.forEach((d) => list.push({ id: d.id, ...d.data() }));
      list.sort((a, b) => (b.timestamp || 0) - (a.timestamp || 0));
      setAdRequests(list);
    } catch (error) {
      console.error("Error fetching solicitudes_publicidad:", error);
    }
  };

  const tipoAnuncioLabel = (t) => (
    t === 'interstitial' ? 'Pantalla completa' : t === 'feed' ? 'Producto destacado' : 'Banner'
  );

  // La app guarda base64 crudo (sin prefijo); el navegador necesita el data URI.
  const imgSrc = (b64) => {
    if (!b64) return '';
    if (b64.startsWith('data:')) return b64;
    return 'data:image/jpeg;base64,' + b64.replace(/\s/g, '');
  };

  // Envía una notificación al vendedor (aparece en su app + push FCM).
  const notifySeller = async (uid, titulo, descripcion) => {
    if (!uid) return;
    try {
      await setDoc(doc(collection(db, "users", uid, "notificaciones")), {
        titulo, descripcion,
        timestamp: Date.now(),
        tipo: "publicidad",
        leida: false
      });
    } catch (e) { console.error("notifySeller error", e); }
  };

  // Aprobar: fijar costo y número de Yape.
  const handleAprobarPublicidad = async (item) => {
    const costo = window.prompt("Costo de la publicidad (S/):", item.costo || "");
    if (costo === null) return;
    const yape = window.prompt("Número de Yape para el pago:", item.yapeNumero || "");
    if (yape === null) return;
    try {
      await updateDoc(doc(db, "solicitudes_publicidad", item.id), {
        estado: "aprobado",
        costo: parseFloat(costo) || 0,
        yapeNumero: yape.trim()
      });
      setAdRequests(adRequests.map(a => a.id === item.id ? { ...a, estado: "aprobado", costo: parseFloat(costo) || 0, yapeNumero: yape.trim() } : a));
      await notifySeller(
        item.uidVendedor,
        "Publicidad aprobada ✅",
        `Tu anuncio fue aprobado. Yapea S/ ${parseFloat(costo) || 0} al ${yape.trim()} y sube tu comprobante para publicarlo.`
      );
      toast.success("Solicitud aprobada. Se envió el número de Yape al vendedor.");
    } catch (e) {
      toast.error("Error al aprobar: " + e.message);
    }
  };

  const handleRechazarPublicidad = async (item) => {
    if (!window.confirm("¿Rechazar esta solicitud de publicidad?")) return;
    try {
      await updateDoc(doc(db, "solicitudes_publicidad", item.id), { estado: "rechazado" });
      setAdRequests(adRequests.map(a => a.id === item.id ? { ...a, estado: "rechazado" } : a));
      await notifySeller(item.uidVendedor, "Publicidad rechazada", "Tu solicitud de publicidad no fue aprobada. Puedes enviar una nueva con otra imagen o datos.");
      toast.success("Solicitud rechazada.");
    } catch (e) {
      toast.error("Error: " + e.message);
    }
  };

  // Publicar: crea el anuncio en 'publicidad' (lo que ve la app) y marca publicado.
  const handlePublicarPublicidad = async (item) => {
    if (!window.confirm("¿Publicar este anuncio en la tienda? (verifica primero el comprobante de pago)")) return;
    try {
      const dias = item.duracionDias || 7;
      const ahora = Date.now();
      const fechaExpiracion = ahora + dias * 24 * 60 * 60 * 1000;
      const ref = doc(collection(db, "publicidad"));
      // Spec 022: la solicitud conserva su base64; al publicar se reparte en `imagenes/mini` y `imagenes/1` del anuncio.
      const hayFoto = !!item.imagen && !esUrlRemota(item.imagen);
      const fotos = hayFoto ? await prepararDesdeBase64(item.imagen) : null;
      const datosAnuncio = {
        tipo: item.tipo || "banner",
        ...(esUrlRemota(item.imagen) ? { imagen: item.imagen } : {}),
        rutaTipo: item.rutaTipo || "ninguno",
        rutaValor: item.rutaValor || "",
        titulo: item.titulo || "",
        nombreTienda: item.nombreTienda || "",
        activo: true,
        prioridad: 1,
        duracionDias: dias,
        fechaExpiracion: fechaExpiracion,
        uidVendedor: item.uidVendedor || "",
        // Spec 023: sin este campo el anuncio desaparece de las listas cuando el cobro está encendido.
        vendedorVenceEl: await vencimientoCopiadoDe({ tipo: 'anuncio', uidVendedor: item.uidVendedor || '' }),
        solicitudId: item.id,
        timestamp: ahora
      };
      if (fotos) {
        await crearDocumentoConImagenes({ coleccion: 'publicidad', tipo: 'publicidad', id: ref.id, datos: datosAnuncio, fotos: { mini: fotos.mini, completas: [fotos.completa] } });
      } else {
        await setDoc(ref, datosAnuncio);
      }
      await updateDoc(doc(db, "solicitudes_publicidad", item.id), { estado: "publicado" });
      setAdRequests(adRequests.map(a => a.id === item.id ? { ...a, estado: "publicado" } : a));
      await notifySeller(item.uidVendedor, "¡Tu publicidad está activa! 🎉", `Tu anuncio ya se muestra en la tienda por ${dias} días.`);
      fetchPublishedAds();
      toast.success("¡Anuncio publicado! Ya aparece en la tienda.");
    } catch (e) {
      toast.error("Error al publicar: " + e.message);
    }
  };

  const fetchSolicitudes = async () => {
    setLoading(true);
    try {
      const querySnapshot = await getDocs(collection(db, "solicitudes_vendedor"));
      const list = [];
      querySnapshot.forEach((doc) => {
        // Aprobar elimina la solicitud; si alguna quedó marcada «Aprobado» no es una solicitud pendiente.
        if (String(doc.data().estado || '').toLowerCase() !== 'aprobado') list.push({ id: doc.id, ...doc.data() });
      });
      setSolicitudes(list);
    } catch (error) {
      console.error("Error fetching solicitudes:", error);
      toast.error("Error al conectar con Firestore: " + error.message);
    } finally {
      setLoading(false);
    }
  };

  const fetchProductos = async () => {
    try {
      const querySnapshot = await getDocs(collection(db, "productos"));
      const list = [];
      querySnapshot.forEach((doc) => {
        list.push({ id: doc.id, ...doc.data() });
      });
      setProductos(list);
    } catch (error) {
      console.error("Error fetching productos:", error);
    }
  };

  const fetchTiendas = async () => {
    try {
      // Spec 010: el DNI ya no está en el perfil público; sale de users/{uid}/privado/datos (una consulta de grupo).
      // Si esa lectura falla, dni queda en null y la tabla dice "No disponible" en vez de "N/A".
      const [querySnapshot, privados] = await Promise.all([
        getDocs(collection(db, "users")),
        leerDatosPrivados().catch((error) => { console.error("Error fetching datos privados:", error); return null; }),
      ]);
      const list = [];
      querySnapshot.forEach((doc) => {
        const data = doc.data();
        if (data.esVendedor === true) {
          list.push({ id: doc.id, ...data, dni: privados ? (privados[doc.id]?.dni || '') : null });
        }
      });
      setTiendas(list);
    } catch (error) {
      console.error("Error fetching tiendas:", error);
    }
  };

  const fetchPromociones = async () => {
    try {
      const querySnapshot = await getDocs(collection(db, "promociones"));
      const list = [];
      querySnapshot.forEach((doc) => {
        list.push({ id: doc.id, ...doc.data() });
      });
      setPromociones(list);
    } catch (error) {
      console.error("Error fetching promociones:", error);
    }
  };

  const toggleProducto = async (id, currentVal) => {
    try {
      const productRef = doc(db, "productos", id);
      await updateDoc(productRef, {
        disponible: !currentVal
      });
      setProductos(productos.map(p => p.id === id ? { ...p, disponible: !currentVal } : p));
      toast.success("Visibilidad del producto actualizada");
    } catch {
      toast.error("Error al actualizar visibilidad");
    }
  };

  const deleteProducto = async (id) => {
    if (window.confirm("¿Eliminar este producto permanentemente?")) {
      try {
        // Spec 030: transacción con su entrada `contenido_borrado` (el vecino afectado sale de `uidVendedor`).
        await borrarDocumentoAuditado({ coleccion: 'productos', id, campoUid: 'uidVendedor', que: 'producto de la tienda', tipoImagenes: 'productos' });
        setProductos(productos.filter(p => p.id !== id));
        toast.success("Producto eliminado con éxito");
      } catch {
        toast.error("Error al eliminar producto");
      }
    }
  };

  const handleAprobarSolicitud = async (solicitud) => {
    setAprobando(true);
    try {
      // Specs 027 y 030: UNA transacción con el rol del vecino (y el nombre del negocio), la verificación de la dirección sellada, la solicitud «Aprobado» y la auditoría.
      await aprobarSolicitudVerificada({
        tipo: 'vendedor', solicitudId: solicitud.id, usuarioUid: solicitud.uid,
        camposUsuario: { esVendedor: true, nombreNegocio: solicitud.nombreNegocio || "Tienda Local" },
      });

      setSolicitudes(solicitudes.filter(s => s.id !== solicitud.id));
      setSelectedItem(null);
      setConfirmandoVendedor(null);
      fetchTiendas(); // Refresh active stores dynamically!

      // Spec 023: regalo de bienvenida (solo con el cobro activo y una vez por cuenta). El rol ya quedó aprobado: si el regalo
      // falla no se revierte nada, se avisa y se puede dar con «Ajustar días» en Membresías.
      try {
        const regalo = await darRegaloDeBienvenida(solicitud.uid, 'tienda');
        toast.success(`¡Solicitud aprobada! ${solicitud.nombre || 'El vecino'} ya puede ingresar al panel de ventas. ${mensajeRegalo(regalo)}`, { duration: 8000 });
      } catch (errorRegalo) {
        toast.error(`Solicitud aprobada, pero el regalo de bienvenida no se pudo dar: ${mensajeDeError(errorRegalo)} Puedes darlo con «Ajustar días» en Membresías.`, { duration: 10000 });
      }
    } catch (error) {
      toast.error(mensajeDeEscritura(error));
    } finally {
      setAprobando(false);
    }
  };

  const handleRechazarSolicitud = async (solicitud) => {
    if (window.confirm("¿Está seguro de rechazar y eliminar esta solicitud?")) {
      try {
        await rechazarSolicitudVendedor(solicitud.id, solicitud.uid || solicitud.id); // borra la solicitud y su dirección privada (con su entrada de auditoría)
        setSolicitudes(solicitudes.filter(s => s.id !== solicitud.id));
        setSelectedItem(null);
        toast.success("Solicitud rechazada y eliminada.");
      } catch (error) {
        toast.error(mensajeDeEscritura(error));
      }
    }
  };

  const handleDeactivateTienda = async (tienda) => {
    if (window.confirm(`¿Desactivar la tienda "${tienda.nombreNegocio || "Tienda Local"}"? El usuario perderá acceso al panel de ventas.`)) {
      try {
        // Spec 030/031: la baja del rol es UNA transacción con su entrada `rol_cambiado` y, si hay solicitud, `estado: 'Baja'` + `resueltoEn`.
        await darDeBajaVendedor(tienda.id);
        setTiendas(tiendas.filter(t => t.id !== tienda.id));
        toast.success("Tienda desactivada correctamente");
      } catch (error) {
        toast.error(mensajeDeEscritura(error));
      }
    }
  };

  const handleUpdateStoreName = async () => {
    if (!newStoreName.trim()) {
      toast.error("El nombre de la tienda no puede estar vacío");
      return;
    }
    try {
      const userRef = doc(db, "users", editingTienda.id);
      await updateDoc(userRef, {
        nombreNegocio: newStoreName.trim()
      });
      setTiendas(tiendas.map(t => t.id === editingTienda.id ? { ...t, nombreNegocio: newStoreName.trim() } : t));
      toast.success("Nombre de la tienda actualizado con éxito");
      setEditingTienda(null);
      setNewStoreName('');
    } catch (error) {
      toast.error("Error al actualizar el nombre: " + error.message);
    }
  };

  // Promotion/Banner Methods with HTML5 Canvas Compression
  const handlePromoImageChange = (e) => elegirFoto(e, setPromoImage);

  const handleAddPromocion = async (e) => {
    e.preventDefault();
    if (!promoImage) {
      toast.error("Por favor seleccione una imagen para el banner");
      return;
    }

    try {
      const newDocRef = doc(collection(db, "promociones"));
      
      // Calculate expiration date in milliseconds if not unlimited
      let fechaFinVal = null;
      if (promoDuration !== 'ilimitado') {
        const days = parseInt(promoDuration, 10);
        fechaFinVal = Date.now() + days * 24 * 60 * 60 * 1000;
      }

      // Spec 022: el banner y sus imágenes (miniatura y completa) se crean en UN lote.
      await crearDocumentoConImagenes({
        coleccion: 'promociones', tipo: 'promociones', id: newDocRef.id,
        fotos: { mini: promoImage.mini, completas: [promoImage.completa] },
        datos: {
        idPromocion: newDocRef.id,
        tipo: promoType,
        targetId: promoTargetId,
        targetNombre: promoTargetNombre,
        prioridad: parseInt(promoPriority, 10) || 1,
        fechaInicio: Date.now(),
        fechaFin: fechaFinVal,
        activa: true,
        // Spec 023: ligado a una tienda → su vencimiento; general → 9999-12-31.
        vendedorVenceEl: await vencimientoCopiadoDe({ tipo: promoType, targetId: promoTargetId }),
        },
      });
      
      toast.success("¡Promoción de Banner publicada con éxito!");
      setShowAddPromo(false);
      setPromoImage(null);
      setPromoType('ninguno');
      setPromoTargetId('');
      setPromoTargetNombre('');
      setPromoPriority(1);
      setPromoDuration('ilimitado');
      fetchPromociones(); // Refresh table!
    } catch (error) {
      toast.error("Error al publicar promoción: " + error.message);
    }
  };

  const handleEditPromoImageChange = (e) => elegirFoto(e, setEditPromoImage);

  const handleUpdatePromocion = async (e) => {
    e.preventDefault();
    try {
      const ref = doc(db, "promociones", editingPromo.id);
      
      let fechaFinVal = editingPromo.fechaFin;
      if (editPromoDuration !== 'keep') {
        if (editPromoDuration === 'ilimitado') {
          fechaFinVal = null;
        } else {
          const days = parseInt(editPromoDuration, 10);
          fechaFinVal = Date.now() + days * 24 * 60 * 60 * 1000;
        }
      }

      const updatedData = {
        prioridad: parseInt(editPromoPriority, 10) || 1,
        tipo: editPromoType,
        targetId: editPromoTargetId,
        targetNombre: editPromoTargetNombre,
        fechaFin: fechaFinVal,
        // Spec 023: si cambió el destino, el vencimiento copiado cambia con él.
        vendedorVenceEl: await vencimientoCopiadoDe({ tipo: editPromoType, targetId: editPromoTargetId }),
      };

      if (editPromoImage) {
        // Foto nueva: el banner y sus imágenes se actualizan en UN lote (spec 022).
        await actualizarDocumentoConImagenes({
          coleccion: 'promociones', tipo: 'promociones', id: editingPromo.id, cambios: updatedData,
          fotos: { mini: editPromoImage.mini, completas: [editPromoImage.completa] }, actual: editingPromo, existente: imagenesDelPrincipal(editingPromo),
        });
      } else {
        await updateDoc(ref, updatedData);
      }
      toast.success("¡Banner publicitario actualizado con éxito!");
      setEditingPromo(null);
      setEditPromoImage(null);
      fetchPromociones();
    } catch (error) {
      toast.error("Error al actualizar banner: " + error.message);
    }
  };

  const togglePromocion = async (id, currentVal) => {
    try {
      const ref = doc(db, "promociones", id);
      await updateDoc(ref, {
        activa: !currentVal
      });
      setPromociones(promociones.map(p => p.id === id ? { ...p, activa: !currentVal } : p));
      toast.success("Visibilidad del banner actualizada");
    } catch {
      toast.error("Error al actualizar estado");
    }
  };

  const deletePromocion = async (id) => {
    if (window.confirm("¿Eliminar este banner de promoción permanentemente?")) {
      try {
        await borrarDocumentoConImagenes({ coleccion: 'promociones', tipo: 'promociones', id }); // el banner y sus imágenes, en un lote
        setPromociones(promociones.filter(p => p.id !== id));
        toast.success("Promoción eliminada con éxito");
      } catch {
        toast.error("Error al eliminar promoción");
      }
    }
  };

  // Load real-time data on mount
  useEffect(() => {
    fetchSolicitudes();
    fetchProductos();
    fetchTiendas();
    fetchPromociones();
    fetchAdRequests();
    fetchPublishedAds();
  }, []);

  const pendientesPublicidad = adRequests.filter(a => a.estado !== 'publicado' && a.estado !== 'rechazado').length;
  const PESTANAS = [
    { id: 'solicitudes', texto: `Solicitudes de venta (${solicitudes.length})` },
    { id: 'productos', texto: `Moderación de productos (${productos.length})` },
    { id: 'tiendas', texto: `Tiendas activas (${tiendas.length})` },
    { id: 'promociones', texto: `Banners de promociones (${promociones.length})` },
    { id: 'publicidad', texto: `Solicitudes de publicidad (${pendientesPublicidad})` },
  ];

  const abrirEditarPromo = (item) => {
    setEditingPromo(item);
    setEditPromoPriority(item.prioridad || 1);
    setEditPromoType(item.tipo || 'ninguno');
    setEditPromoTargetId(item.targetId || '');
    setEditPromoTargetNombre(item.targetNombre || '');
    setEditPromoDuration('keep');
    setEditPromoImage(null);
  };

  const tonoPublicidad = (estado) => (estado === 'publicado' ? 'success' : estado === 'rechazado' ? 'error' : 'accent');

  return (
    <div>
      <PageHeader
        title="Tienda"
        subtitle="Solicitudes de vendedores, moderación de productos, tiendas activas y publicidad."
      />

      <div className="tabs-container" role="tablist" aria-label="Secciones de la tienda">
        {PESTANAS.map((t) => (
          <button key={t.id} role="tab" aria-selected={activeTab === t.id} className={`tab-btn ${activeTab === t.id ? 'active' : ''}`} onClick={() => setActiveTab(t.id)}>
            {t.texto}
          </button>
        ))}
      </div>

      {activeTab === 'publicidad' && (
        adRequests.length === 0 ? (
          <div className="card"><EmptyState icon={Store} title="No hay solicitudes de publicidad" text="Cuando un vendedor pida un anuncio, lo verás aquí." /></div>
        ) : (
          <Table caption="Solicitudes de publicidad de los vendedores">
            <thead>
              <tr><th scope="col">Anuncio</th><th scope="col">Tienda</th><th scope="col">Tipo</th><th scope="col">Destino</th><th scope="col">Estado</th><th scope="col">Acciones</th></tr>
            </thead>
            <tbody>
              {adRequests.map(item => (
                <tr key={item.id}>
                  <td>
                    {item.imagen ? (
                      <button type="button" className="thumb-button" onClick={() => setSelectedAd(item)} aria-label={`Ver el anuncio de ${item.nombreTienda || 'la tienda'}`}>
                        <img src={imgSrc(item.imagen)} alt="" className="thumb thumb--wide" />
                      </button>
                    ) : "—"}
                  </td>
                  <td className="cell-strong">{item.nombreTienda || "Tienda"}</td>
                  <td>{tipoAnuncioLabel(item.tipo)}</td>
                  <td className="cell-muted">
                    {item.rutaTipo === 'url' ? item.rutaValor
                      : item.rutaTipo === 'producto' ? `Producto: ${item.rutaValor}`
                      : item.rutaTipo === 'tienda' ? 'Su tienda' : 'Ninguno'}
                  </td>
                  <td><Badge tone={tonoPublicidad(item.estado)}>{item.estado || 'pendiente'}</Badge></td>
                  <td>
                    <div className="row-actions">
                      <Button variant="text" icon={Eye} onClick={() => setSelectedAd(item)}>Ver</Button>
                      {item.estado !== 'publicado' && item.estado !== 'rechazado' && (
                        <>
                          <Button variant="success" onClick={() => handleAprobarPublicidad(item)}>
                            {item.estado === 'aprobado' || item.estado === 'pagado' ? 'Editar costo/Yape' : 'Aprobar'}
                          </Button>
                          <Button onClick={() => handlePublicarPublicidad(item)}>Publicar</Button>
                          <Button variant="danger" onClick={() => handleRechazarPublicidad(item)}>Rechazar</Button>
                        </>
                      )}
                    </div>
                  </td>
                </tr>
              ))}
            </tbody>
          </Table>
        )
      )}

      {selectedAd && (
        <Modal title={selectedAd.nombreTienda || 'Anuncio'} onClose={() => setSelectedAd(null)}>
          <p><b>Tipo:</b> {tipoAnuncioLabel(selectedAd.tipo)}</p>
          <p><b>Costo:</b> S/ {selectedAd.costo || 0} &nbsp; <b>Yape:</b> {selectedAd.yapeNumero || '—'}</p>
          <p className="field-label">Imagen del anuncio</p>
          {selectedAd.imagen && <img src={imgSrc(selectedAd.imagen)} alt="Imagen del anuncio" className="full-img" />}
          <p className="field-label">Comprobante de pago (Yape)</p>
          {selectedAd.comprobante ? (
            <img src={imgSrc(selectedAd.comprobante)} alt="Comprobante de pago" className="full-img" />
          ) : (
            <p className="cell-muted">Aún no se ha subido el comprobante.</p>
          )}
        </Modal>
      )}

      {editingAd && (
        <Modal
          title="Editar anuncio"
          onClose={() => setEditingAd(null)}
          footer={
            <>
              <Button variant="secondary" icon={X} onClick={() => setEditingAd(null)}>Cancelar</Button>
              <Button variant="success" icon={Check} type="submit" form="form-anuncio">Guardar</Button>
            </>
          }
        >
          <form id="form-anuncio" onSubmit={handleUpdatePublishedAd}>
            <Field label="Duración">
              <select value={editAdDuracion} onChange={(e) => setEditAdDuracion(e.target.value)}>
                <option value="keep">Mantener tiempo actual ({tiempoRestante(editingAd)})</option>
                <option value="7">7 días desde hoy</option>
                <option value="15">15 días desde hoy</option>
                <option value="30">30 días desde hoy</option>
                <option value="ilimitado">Ilimitado</option>
              </select>
            </Field>

            <Field label="Prioridad">
              <input type="number" min="1" value={editAdPrioridad} onChange={(e) => setEditAdPrioridad(e.target.value)} />
            </Field>

            <Field label="Destino del anuncio">
              <select value={editAdRutaTipo} onChange={(e) => setEditAdRutaTipo(e.target.value)}>
                <option value="tienda">A la tienda</option>
                <option value="producto">A un producto (ID)</option>
                <option value="url">A un enlace (URL)</option>
                <option value="ninguno">Ninguno</option>
              </select>
            </Field>
            {editAdRutaTipo === 'producto' && (() => {
              // Productos del vendedor del anuncio; si no hay coincidencias
              // (uidVendedor ausente o distinto), se muestran todos para no bloquear.
              const delVendedor = productos.filter(p => editingAd?.uidVendedor && p.uidVendedor === editingAd.uidVendedor);
              const lista = delVendedor.length > 0 ? delVendedor : productos;
              return (
                <Field label="Producto">
                  <select value={editAdRutaValor} onChange={(e) => setEditAdRutaValor(e.target.value)}>
                    <option value="">— Elige un producto —</option>
                    {lista.map(p => <option key={p.id} value={p.id}>{p.nombre} (S/ {p.precio})</option>)}
                  </select>
                </Field>
              );
            })()}
            {editAdRutaTipo === 'url' && (
              <Field label="Enlace (URL)">
                <input type="text" value={editAdRutaValor} onChange={(e) => setEditAdRutaValor(e.target.value)} placeholder="https://..." />
              </Field>
            )}

            <Field label="Cambiar imagen (opcional)"><input type="file" accept="image/*" onChange={handleEditAdImageChange} /></Field>
            {editAdImage
              ? <img src={editAdImage.vista} alt="Vista previa del anuncio" className="preview-img" />
              : (imagenDeLista('publicidad', editingAd, 'imagen', 'preview-img', editingAd.imagenesVersion ? '1' : 'mini') || <p className="cell-muted">Sin imagen</p>)}
          </form>
        </Modal>
      )}

      {activeTab === 'solicitudes' && (
        loading ? (
          <p className="cell-empty" role="status">Cargando solicitudes...</p>
        ) : solicitudes.length === 0 ? (
          <div className="card"><EmptyState icon={Store} title="No hay solicitudes pendientes" text="Cuando un vecino pida ser vendedor, aparecerá aquí." /></div>
        ) : (
          <Table caption="Solicitudes de vendedores pendientes">
            <thead>
              <tr><th scope="col">Negocio</th><th scope="col">DNI responsable</th><th scope="col">Contacto</th><th scope="col">Estado</th><th scope="col">Acciones</th></tr>
            </thead>
            <tbody>
              {solicitudes.map(item => (
                <tr key={item.id}>
                  <td className="cell-strong">{item.nombreNegocio || "Negocio sin nombre"}</td>
                  <td>{item.dni}</td>
                  <td>{item.contacto}</td>
                  <td><Badge tone="accent">{item.estado || "Pendiente"}</Badge></td>
                  <td>
                    <Button variant="secondary" icon={Eye} onClick={() => setSelectedItem(item)} aria-label={`Ver solicitud de ${item.nombreNegocio || 'este negocio'}`}>Ver solicitud</Button>
                  </td>
                </tr>
              ))}
            </tbody>
          </Table>
        )
      )}

      {activeTab === 'productos' && (
        productos.length === 0 ? (
          <div className="card"><EmptyState icon={Store} title="No hay productos" text="Aún no hay productos registrados en la tienda." /></div>
        ) : (
          <Table caption="Productos de la tienda">
            <thead>
              <tr><th scope="col">Producto</th><th scope="col">Precio</th><th scope="col">Categoría</th><th scope="col">Vendedor</th><th scope="col">Visible</th><th scope="col">Acciones</th></tr>
            </thead>
            <tbody>
              {productos.map(item => (
                <tr key={item.id}>
                  <td className="cell-strong">{item.nombre}</td>
                  <td>S/ {item.precio}</td>
                  <td>{item.categoria}</td>
                  <td>{item.vendedorNombre || "Vendedor local"}</td>
                  <td>
                    <label className="toggle-switch">
                      <input type="checkbox" aria-label={`Mostrar ${item.nombre} en la app`} checked={item.disponible ?? true} onChange={() => toggleProducto(item.id, item.disponible ?? true)} />
                      <span className="slider"></span>
                    </label>
                  </td>
                  <td>
                    <Button variant="text" icon={Trash2} className="btn--text-danger" onClick={() => deleteProducto(item.id)} aria-label={`Eliminar ${item.nombre}`}>Eliminar</Button>
                  </td>
                </tr>
              ))}
            </tbody>
          </Table>
        )
      )}

      {activeTab === 'tiendas' && (
        tiendas.length === 0 ? (
          <div className="card"><EmptyState icon={Store} title="No hay tiendas activas" text="Las tiendas aprobadas aparecerán aquí." /></div>
        ) : (
          <Table caption="Tiendas activas">
            <thead>
              <tr><th scope="col">Nombre de la tienda</th><th scope="col">Propietario</th><th scope="col">DNI</th><th scope="col">Estado</th><th scope="col">Acciones</th></tr>
            </thead>
            <tbody>
              {tiendas.map(item => (
                <tr key={item.id}>
                  <td className="cell-strong">{item.nombreNegocio || "Tienda local"}</td>
                  <td>{item.nombre || "Vecino de Cruce"}</td>
                  <td>{item.dni === null ? "No disponible" : (item.dni || "N/A")}</td>
                  <td><Badge tone="success">Activa</Badge></td>
                  <td>
                    <div className="row-actions">
                      <Button variant="text" icon={Edit2} onClick={() => { setEditingTienda(item); setNewStoreName(item.nombreNegocio || ''); }} aria-label={`Editar nombre de ${item.nombreNegocio || 'la tienda'}`}>Editar nombre</Button>
                      <Button variant="text" icon={Trash2} className="btn--text-danger" onClick={() => handleDeactivateTienda(item)} aria-label={`Desactivar ${item.nombreNegocio || 'la tienda'}`}>Desactivar</Button>
                    </div>
                  </td>
                </tr>
              ))}
            </tbody>
          </Table>
        )
      )}

      {activeTab === 'promociones' && (
        <div>
          <div className="toolbar">
            <Button variant="success" icon={Plus} onClick={() => setShowAddPromo(true)}>Crear banner publicitario</Button>
          </div>

          {promociones.length === 0 ? (
            <div className="card"><EmptyState icon={Store} title="No hay banners" text="Crea el primer banner de promoción para la tienda." /></div>
          ) : (
            <Table caption="Banners de promociones">
              <thead>
                <tr><th scope="col">Banner</th><th scope="col">Enlace</th><th scope="col">Destino (ID / nombre)</th><th scope="col" className="col-center">Prioridad</th><th scope="col">Vigencia</th><th scope="col">Activa</th><th scope="col">Acciones</th></tr>
              </thead>
              <tbody>
                {promociones.map(item => (
                  <tr key={item.id}>
                    <td>{imagenDeLista('promociones', item, 'imagen', 'thumb thumb--banner') || <span className="cell-muted">Sin imagen</span>}</td>
                    <td><Badge tone="accent">{item.tipo}</Badge></td>
                    <td>
                      <p className="cell-strong">{item.targetNombre || "Publicidad estática"}</p>
                      <span className="cell-muted">{item.targetId || "N/A"}</span>
                    </td>
                    <td className="col-center cell-strong">{item.prioridad || 1}</td>
                    <td>
                      {item.fechaFin ? (
                        <Badge tone={Date.now() > item.fechaFin ? 'error' : 'success'}>
                          {Date.now() > item.fechaFin ? 'Expiró: ' : 'Expira: '}
                          {new Date(item.fechaFin).toLocaleDateString()}
                        </Badge>
                      ) : (
                        <Badge tone="success">Ilimitado</Badge>
                      )}
                    </td>
                    <td>
                      <label className="toggle-switch">
                        <input type="checkbox" aria-label="Banner activo" checked={item.activa ?? true} onChange={() => togglePromocion(item.id, item.activa ?? true)} />
                        <span className="slider"></span>
                      </label>
                    </td>
                    <td>
                      <div className="row-actions">
                        <Button variant="text" icon={Edit2} onClick={() => abrirEditarPromo(item)} aria-label="Editar el banner">Editar</Button>
                        <Button variant="text" icon={Trash2} className="btn--text-danger" onClick={() => deletePromocion(item.id)} aria-label="Eliminar el banner">Eliminar</Button>
                      </div>
                    </td>
                  </tr>
                ))}
              </tbody>
            </Table>
          )}

          <h2 className="section-title">Anuncios de vendedores publicados ({publishedAds.length})</h2>
          {publishedAds.length === 0 ? (
            <div className="card"><EmptyState icon={Store} title="No hay anuncios publicados" text="Los anuncios aprobados de los vendedores aparecerán aquí." /></div>
          ) : (
            <Table caption="Anuncios de vendedores publicados">
              <thead>
                <tr><th scope="col">Anuncio</th><th scope="col">Tienda</th><th scope="col">Tipo</th><th scope="col">Tiempo restante</th><th scope="col">Caduca</th><th scope="col">Activa</th><th scope="col">Acciones</th></tr>
              </thead>
              <tbody>
                {publishedAds.map(ad => (
                  <tr key={ad.id}>
                    <td>{imagenDeLista('publicidad', ad, 'imagen', 'thumb thumb--wide') || "—"}</td>
                    <td className="cell-strong">{ad.nombreTienda || ad.titulo || "Anuncio"}</td>
                    <td>{tipoAnuncioLabel(ad.tipo)}</td>
                    <td className={tiempoRestante(ad) === 'Expirado' ? 'cell-error' : undefined}>{tiempoRestante(ad)}</td>
                    <td>{fechaCaducidad(ad)}</td>
                    <td>
                      <label className="toggle-switch">
                        <input type="checkbox" aria-label="Anuncio activo" checked={ad.activo ?? true} onChange={() => togglePublishedAd(ad.id, ad.activo ?? true)} />
                        <span className="slider"></span>
                      </label>
                    </td>
                    <td>
                      <div className="row-actions">
                        <Button variant="text" icon={Edit2} onClick={() => openEditAd(ad)} aria-label="Editar el anuncio">Editar</Button>
                        <Button variant="text" icon={Trash2} className="btn--text-danger" onClick={() => deletePublishedAd(ad.id)} aria-label="Eliminar el anuncio">Eliminar</Button>
                      </div>
                    </td>
                  </tr>
                ))}
              </tbody>
            </Table>
          )}
        </div>
      )}

      {selectedItem && !confirmandoVendedor && (
        <ModalSolicitudVendedor
          key={selectedItem.id}
          solicitud={selectedItem}
          onClose={() => setSelectedItem(null)}
          onRechazar={handleRechazarSolicitud}
          onAprobar={setConfirmandoVendedor}
        />
      )}

      {confirmandoVendedor && (
        <Modal
          title={`¿Aprobar a ${confirmandoVendedor.nombre || confirmandoVendedor.nombreNegocio || 'este vecino'} como vendedor?`}
          size="sm"
          onClose={aprobando ? () => {} : () => setConfirmandoVendedor(null)}
          footer={
            <>
              <Button variant="secondary" onClick={() => setConfirmandoVendedor(null)} disabled={aprobando}>Cancelar</Button>
              <Button variant="success" icon={Check} loading={aprobando} onClick={() => handleAprobarSolicitud(confirmandoVendedor)}>{aprobando ? 'Aprobando…' : 'Aprobar vendedor'}</Button>
            </>
          }
        >
          <p className="cell-muted modal-lead">
            <strong>{confirmandoVendedor.nombre || 'Este vecino'}</strong> podrá vender de inmediato con su negocio «{confirmandoVendedor.nombreNegocio || 'Tienda Local'}».
            Si el cobro de la membresía está encendido, también recibirá sus días gratis de bienvenida (una sola vez).
          </p>
          <p className="cell-muted">Confirmas que <strong>verificaste en persona</strong> la dirección del negocio; queda anotado que fuiste tú y cuándo. La solicitud queda como aprobada.</p>
        </Modal>
      )}

      {editingTienda && (
        <Modal
          title="Editar nombre de la tienda"
          onClose={() => setEditingTienda(null)}
          footer={
            <>
              <Button variant="secondary" icon={X} onClick={() => setEditingTienda(null)}>Cancelar</Button>
              <Button variant="success" icon={Check} onClick={handleUpdateStoreName}>Guardar</Button>
            </>
          }
        >
          <Field label="Nombre oficial de la tienda">
            <input type="text" value={newStoreName} onChange={(e) => setNewStoreName(e.target.value)} placeholder="Ej: HELADERÍA DIANITA" />
          </Field>
        </Modal>
      )}

      {showAddPromo && (
        <Modal
          title="Crear banner promocional"
          onClose={() => setShowAddPromo(false)}
          footer={
            <>
              <Button variant="secondary" icon={X} onClick={() => setShowAddPromo(false)}>Cancelar</Button>
              <Button variant="success" icon={Check} type="submit" form="form-banner-nuevo">Publicar banner</Button>
            </>
          }
        >
          <form id="form-banner-nuevo" onSubmit={handleAddPromocion}>
            <Field label="Imagen del banner (formato horizontal)">
              <input type="file" accept="image/*" onChange={handlePromoImageChange} required />
            </Field>
            {promoImage && <img src={promoImage.vista} alt="Vista previa del banner" className="preview-img" />}

            <PromoFields
              tiendas={tiendas} productos={productos}
              type={promoType} onTypeChange={(v) => { setPromoType(v); setPromoTargetId(''); setPromoTargetNombre(''); }}
              targetId={promoTargetId} onTargetChange={(id, nombre) => { setPromoTargetId(id); setPromoTargetNombre(nombre); }}
              priority={promoPriority} onPriorityChange={setPromoPriority}
              duration={promoDuration} onDurationChange={setPromoDuration}
            />
          </form>
        </Modal>
      )}

      {editingPromo && (
        <Modal
          title="Editar banner promocional"
          onClose={() => setEditingPromo(null)}
          footer={
            <>
              <Button variant="secondary" icon={X} onClick={() => setEditingPromo(null)}>Cancelar</Button>
              <Button variant="success" icon={Check} type="submit" form="form-banner-editar">Guardar cambios</Button>
            </>
          }
        >
          <form id="form-banner-editar" onSubmit={handleUpdatePromocion}>
            <Field label="Actualizar imagen (opcional)">
              <input type="file" accept="image/*" onChange={handleEditPromoImageChange} />
            </Field>
            {editPromoImage
              ? <img src={editPromoImage.vista} alt="Vista previa de la nueva imagen" className="preview-img" />
              : (imagenDeLista('promociones', editingPromo, 'imagen', 'preview-img', editingPromo.imagenesVersion ? '1' : 'mini') || <p className="cell-muted">Sin imagen</p>)}

            <PromoFields
              edit tiendas={tiendas} productos={productos}
              type={editPromoType} onTypeChange={(v) => { setEditPromoType(v); setEditPromoTargetId(''); setEditPromoTargetNombre(''); }}
              targetId={editPromoTargetId} onTargetChange={(id, nombre) => { setEditPromoTargetId(id); setEditPromoTargetNombre(nombre); }}
              priority={editPromoPriority} onPriorityChange={setEditPromoPriority}
              duration={editPromoDuration} onDurationChange={setEditPromoDuration}
            />
          </form>
        </Modal>
      )}
    </div>
  );
};

export default Tienda;
