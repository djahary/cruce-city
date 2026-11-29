import { useState, useEffect } from 'react';
import { Save, Send, Bell, Palette } from 'lucide-react';
import toast from 'react-hot-toast';
import { db } from '../firebase/config';
import { collection, addDoc, doc, getDoc, getDocs, setDoc } from 'firebase/firestore';
import { Button, Card, Field, PageHeader } from '../components/ui';
import { guardarTema, leerTema } from '../tema';

const TEMAS = [
  { valor: 'sistema', nombre: 'Sistema', ayuda: 'Igual que tu computadora' },
  { valor: 'claro', nombre: 'Claro', ayuda: 'Fondo crema' },
  { valor: 'oscuro', nombre: 'Oscuro', ayuda: 'Fondo oscuro, descansa la vista' },
];

const Configuracion = () => {
  const [config, setConfig] = useState({
    whatsapp: "999 888 777"
  });
  const [tema, setTema] = useState(leerTema);

  const elegirTema = (valor) => {
    setTema(valor);
    guardarTema(valor);
  };

  const fetchConfig = async () => {
    try {
      const docSnap = await getDoc(doc(db, "appConfig", "global"));
      if (docSnap.exists()) {
        setConfig(docSnap.data());
      }
    } catch (error) {
      console.error("Error loading app config:", error);
    }
  };

  useEffect(() => {
    fetchConfig();
  }, []);

  const handleSaveConfig = async (e) => {
    e.preventDefault();
    const formData = new FormData(e.target);
    const whatsapp = formData.get("whatsapp");

    const loadingToast = toast.loading("Guardando cambios...");
    try {
      await setDoc(doc(db, "appConfig", "global"), {
        whatsapp,
        timestamp: Date.now()
      }, { merge: true });
      toast.dismiss(loadingToast);
      toast.success("Ajustes de la aplicación actualizados en Firestore");
    } catch (error) {
      toast.dismiss(loadingToast);
      toast.error("Error al guardar configuración: " + error.message);
    }
  };

  const handleSendPush = async (e) => {
    e.preventDefault();
    const formData = new FormData(e.target);
    const title = formData.get("titulo");
    const body = formData.get("descripcion");
    const link = formData.get("link");

    const loadingToast = toast.loading("Enviando difusión masiva a todos los vecinos...");
    try {
      // 1. Obtener todos los usuarios registrados
      const usersSnapshot = await getDocs(collection(db, "users"));

      const promises = [];
      usersSnapshot.forEach((userDoc) => {
        const userId = userDoc.id;
        // 2. Escribir la notificación en la subcolección de cada usuario
        promises.push(
          addDoc(collection(db, "users", userId, "notificaciones"), {
            titulo: title,
            descripcion: body,
            link: link || "",
            tipo: "global",
            leida: false,
            timestamp: Date.now()
          })
        );
      });

      // También lo registramos en la colección global para historial
      promises.push(
        addDoc(collection(db, "notificaciones"), {
          titulo: title,
          descripcion: body,
          link: link || "",
          timestamp: Date.now()
        })
      );

      await Promise.all(promises);

      toast.dismiss(loadingToast);
      toast.success(`¡Difusión masiva enviada con éxito a ${usersSnapshot.size} vecinos!`);
      e.target.reset();
    } catch (error) {
      toast.dismiss(loadingToast);
      toast.error("Error al enviar difusión: " + error.message);
    }
  };

  const campo = (clave) => ({
    name: clave,
    value: config[clave],
    onChange: (e) => setConfig({ ...config, [clave]: e.target.value }),
    required: true,
  });

  return (
    <div>
      <PageHeader title="Configuración" subtitle="Ajustes de la aplicación, avisos a los vecinos y apariencia del panel." />

      <div className="grid-2">

        {/* APARIENCIA */}
        <Card title="Apariencia del panel" className="grid-2__full">
          <fieldset className="theme-picker">
            <legend className="sr-only">Tema de color</legend>
            {TEMAS.map((t) => (
              <label key={t.valor} className={`theme-option ${tema === t.valor ? 'is-selected' : ''}`}>
                <input
                  type="radio"
                  name="tema"
                  value={t.valor}
                  checked={tema === t.valor}
                  onChange={() => elegirTema(t.valor)}
                />
                <Palette size={20} aria-hidden="true" />
                <span className="theme-option__name">{t.nombre}</span>
                <span className="theme-option__help">{t.ayuda}</span>
              </label>
            ))}
          </fieldset>
        </Card>

        {/* APP CONFIG */}
        <Card title="Ajustes de la aplicación">
          <form onSubmit={handleSaveConfig}>
            <Field label="Soporte técnico / ayuda (WhatsApp)"><input type="text" {...campo('whatsapp')} /></Field>
            <div className="form-actions form-actions--between">
              <span className="cell-muted">Versión de la app: v1.0.0</span>
              <Button type="submit" icon={Save}>Guardar cambios</Button>
            </div>
          </form>
        </Card>

        {/* PUSH NOTIFICATIONS */}
        <Card className="card--warning">
          <div className="card__head card__head--start">
            <Bell className="text-warning" aria-hidden="true" />
            <h2 className="card__title">Aviso masivo (notificación)</h2>
          </div>
          <p className="cell-muted modal-lead">
            Envía una alerta directa a los teléfonos de todos los vecinos registrados en Cruce City.
          </p>
          <form onSubmit={handleSendPush}>
            <Field label="Título del aviso"><input type="text" name="titulo" placeholder="Ej: ¡Reunión vecinal urgente!" required /></Field>
            <Field label="Mensaje"><textarea name="descripcion" rows="4" placeholder="Detalle del comunicado..." required></textarea></Field>
            <Field label="Enlace opcional (URL)"><input type="url" name="link" placeholder="https://..." /></Field>
            <div className="form-actions">
              <Button variant="warning" type="submit" icon={Send}>Enviar aviso ahora</Button>
            </div>
          </form>
        </Card>

      </div>
    </div>
  );
};

export default Configuracion;
