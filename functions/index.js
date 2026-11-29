const functions = require('firebase-functions');
const admin = require('firebase-admin');
admin.initializeApp();

const DEFAULT_CHANNEL = 'cruce_city_notificaciones';
const MESSAGES_CHANNEL = 'mensajes_chat';

// ============================================================================
// HELPERS (API HTTP v1 — el API heredado de Cloud Messaging está inhabilitado)
// ============================================================================

/** Convierte un objeto de data a strings (FCM v1 exige valores string). */
function stringifyData(data) {
  const out = {};
  if (!data) return out;
  for (const k of Object.keys(data)) {
    const v = data[k];
    if (v === undefined || v === null) continue;
    out[k] = String(v);
  }
  return out;
}

/** Envía a un token concreto. Si el token es inválido, lo borra del usuario. */
async function sendToToken(token, { title, body, channelId, data, userId }) {
  if (!token) return null;
  const message = {
    token,
    notification: { title, body },
    data: stringifyData(data),
    android: {
      priority: 'high',
      notification: {
        sound: 'default',
        channelId: channelId || DEFAULT_CHANNEL,
      },
    },
  };
  try {
    return await admin.messaging().send(message);
  } catch (err) {
    const code = err && err.code;
    if (
      userId &&
      (code === 'messaging/registration-token-not-registered' ||
        code === 'messaging/invalid-registration-token' ||
        code === 'messaging/invalid-argument')
    ) {
      // Token muerto: lo limpiamos para no reintentar siempre.
      // (el token vive en users/{uid}/dispositivo/fcm, fuera del perfil público: decisión 0023)
      await admin
        .firestore()
        .doc('users/' + userId + '/dispositivo/fcm')
        .delete()
        .catch(() => {});
    }
    console.error('Error enviando FCM:', code || err);
    return null;
  }
}

/** Envía a un topic. */
async function sendToTopic(topic, { title, body, channelId, data }) {
  const message = {
    topic,
    notification: { title, body },
    data: stringifyData(data),
    android: {
      priority: 'high',
      notification: {
        sound: 'default',
        channelId: channelId || DEFAULT_CHANNEL,
      },
    },
  };
  try {
    return await admin.messaging().send(message);
  } catch (err) {
    console.error('Error enviando FCM (topic):', (err && err.code) || err);
    return null;
  }
}

/** Lee el token FCM de un usuario. */
async function getUserToken(userId) {
  // El perfil (data) y, aparte, el token privado del dispositivo (users/{uid}/dispositivo/fcm)
  const db = admin.firestore();
  const [ref, disp] = await Promise.all([db.collection('users').doc(userId).get(), db.doc('users/' + userId + '/dispositivo/fcm').get()]);
  if (!ref.exists) return { token: null, data: null };
  return { token: (disp.exists && disp.data().fcmToken) || null, data: ref.data() };
}

// ============================================================================
// 0. PUSH DE MENSAJES DE CHAT  (chats/{chatId})  →  AL RECEPTOR
//    Se dispara al cambiar el último mensaje del chat. Como el id del chat ES
//    el id del documento, el deep-link SIEMPRE va completo (no depende de lo
//    que escriba la app del emisor).
// ============================================================================
exports.onNewChatMessage = functions.firestore
  .document('chats/{chatId}')
  .onWrite(async (change, context) => {
    const after = change.after.exists ? change.after.data() : null;
    if (!after) return null;
    const before = change.before.exists ? change.before.data() : null;

    const senderId = after.lastMessageSenderId;
    const message = after.lastMessage;
    const msgTime = after.lastMessageTime || 0;
    if (!senderId || !message) return null;
    if (after.lastMessageSeen === true) return null;
    // Sólo cuando cambia el último mensaje (no en otras escrituras del doc).
    if (before && (before.lastMessageTime || 0) === msgTime) return null;

    const chatId = context.params.chatId;

    // Receptor: el participante distinto al emisor (o deducido del chatId).
    const participants = Array.isArray(after.participants) ? after.participants : [];
    let receiverId = participants.find((p) => p && p !== senderId);
    if (!receiverId) {
      const parts = chatId
        .split('_')
        .filter((p) => p && p !== 'social' && p !== 'store');
      receiverId = parts.find((p) => p !== senderId);
    }
    if (!receiverId) {
      console.log('onNewChatMessage: sin receptor para', chatId);
      return null;
    }

    // Respetar el silenciado del chat por parte del receptor.
    if (after.muted && after.muted[receiverId] === true) return null;

    const { token: receiverToken } = await getUserToken(receiverId);
    if (!receiverToken) {
      console.log('onNewChatMessage: receptor', receiverId, 'sin fcmToken');
      return null;
    }

    const { data: senderData } = await getUserToken(senderId);
    let senderName = (senderData && senderData.nombre) || 'Vecino';
    if (chatId.endsWith('_store')) senderName = senderName + ' (Tienda) 🛒';

    return sendToToken(receiverToken, {
      title: senderName,
      body: String(message).slice(0, 200),
      channelId: MESSAGES_CHANNEL,
      userId: receiverId,
      data: {
        tipo: 'chat',
        openChatId: chatId,
        openPeerUid: senderId,
        openPeerName: senderName,
        chatId: chatId,
        peerUid: senderId,
        peerName: senderName,
      },
    });
  });

// ============================================================================
// 1. NOTIFICACIÓN: NUEVA NOTICIA PUBLICADA (A TODOS)
// ============================================================================
exports.onNewNoticia = functions.firestore
  .document('news/{noticiaId}')
  .onCreate(async (snap, context) => {
    const data = snap.data();
    if (data.estado !== 'Publicado') return null;

    return sendToTopic('all_users', {
      title: '📰 Nueva Noticia: ' + data.titulo,
      body: 'Se ha publicado un nuevo comunicado en ' + data.ubicacion,
      data: { noticiaId: context.params.noticiaId, tipo: 'noticia' },
    });
  });

// ============================================================================
// 2. NOTIFICACIÓN: OBRA ACTUALIZADA (A TODOS)
// ============================================================================
exports.onObraUpdated = functions.firestore
  .document('public_works/{obraId}/actualizaciones/{updateId}')
  .onCreate(async (snap, context) => {
    const data = snap.data();
    const obraRef = await admin
      .firestore()
      .collection('public_works')
      .doc(context.params.obraId)
      .get();
    const tituloObra = obraRef.exists ? obraRef.data().titulo : 'Plan de Obras';

    return sendToTopic('all_users', {
      title: '🚧 Avance en ' + tituloObra,
      body: data.mensaje || 'Se ha registrado una nueva actualización en la obra.',
      data: { obraId: context.params.obraId, tipo: 'obra' },
    });
  });

// ============================================================================
// 3. NOTIFICACIÓN: SOLICITUD APROBADA (VENDEDOR O CHOFER) -> AL USUARIO
// ============================================================================
exports.onSolicitudVendedorUpdate = functions.firestore
  .document('solicitudes_vendedor/{solicitudId}')
  .onUpdate(async (change) => {
    const newValue = change.after.data();
    const prevValue = change.before.data();
    if (newValue.estado !== 'Aprobado' || prevValue.estado === 'Aprobado') return null;

    const { token } = await getUserToken(newValue.uid);
    if (!token) return null;

    return sendToToken(token, {
      title: '✅ ¡Solicitud Aprobada!',
      body: 'Tu negocio ' + newValue.negocio + ' ha sido verificado. Ya puedes vender en la app.',
      userId: newValue.uid,
      data: { tipo: 'vendedor' },
    });
  });

exports.onSolicitudChoferUpdate = functions.firestore
  .document('solicitudes_chofer/{solicitudId}')
  .onUpdate(async (change) => {
    const newValue = change.after.data();
    const prevValue = change.before.data();
    if (newValue.estado !== 'Aprobado' || prevValue.estado === 'Aprobado') return null;

    const { token } = await getUserToken(newValue.uid);
    if (!token) return null;

    return sendToToken(token, {
      title: '🚕 ¡Bienvenido a iTaxi!',
      body: 'Tu solicitud como chofer fue aprobada. Ya puedes recibir viajes.',
      userId: newValue.uid,
      data: { tipo: 'chofer' },
    });
  });

// ============================================================================
// 5. NOTIFICACIÓN: iTAXI (VIAJE ACEPTADO)
// ============================================================================
exports.onViajeAceptado = functions.firestore
  .document('viajes/{viajeId}')
  .onUpdate(async (change) => {
    const newValue = change.after.data();
    const prevValue = change.before.data();
    if (!(newValue.estado === 'En Camino' && prevValue.estado === 'Buscando')) return null;

    const { token } = await getUserToken(newValue.uidPasajero);
    if (!token) return null;

    return sendToToken(token, {
      title: '🚖 Tu chofer está en camino',
      body: newValue.nombreChofer + ' ha aceptado tu viaje y está en ruta hacia ti.',
      userId: newValue.uidPasajero,
      data: { tipo: 'viaje' },
    });
  });

// ============================================================================
// 6. NOTIFICACIÓN CENTRALIZADA: NUEVA NOTIFICACIÓN INTERNA -> PUSH (FCM)
//    (incluye llamadas: tipo "llamada")
// ============================================================================
exports.onNewUserNotification = functions.firestore
  .document('users/{userId}/notificaciones/{notificacionId}')
  .onCreate(async (snap, context) => {
    const data = snap.data();
    const userId = context.params.userId;

    const tipo = data.tipo || 'comunidad';
    // Los mensajes de chat los envía `onNewChatMessage` (con deep-link completo).
    // Aquí los ignoramos para no mandar una notificación duplicada.
    if (tipo === 'chat') return null;

    const { token } = await getUserToken(userId);
    if (!token) return null;

    return sendToToken(token, {
      title: data.titulo || 'Nueva notificación 📢',
      body: data.descripcion || '',
      channelId: DEFAULT_CHANNEL,
      userId: userId,
      data: { tipo },
    });
  });

// ============================================================================
// 7. NOTIFICACIÓN: DIFUSIÓN GLOBAL (DESDE EL PANEL DE ADMINISTRACIÓN)
// ============================================================================
exports.onGlobalBroadcast = functions.firestore
  .document('notificaciones/{notifId}')
  .onCreate(async (snap) => {
    const data = snap.data();
    return sendToTopic('all_users', {
      title: data.titulo || 'Comunicado Oficial 📢',
      body: data.descripcion || '',
      data: { link: data.link || '', tipo: 'global' },
    });
  });
