import { useState, useEffect } from 'react';
import { Search, Ban, CheckCircle, AlertTriangle, Users, Phone, KeyRound } from 'lucide-react';
import toast from 'react-hot-toast';
import { db } from '../firebase/config';
import { collection, getDocs } from 'firebase/firestore';
import { Badge, Button, EmptyState, Field, Modal, PageHeader, Table } from '../components/ui';
import { leerDatosPrivados, mensajeDeEscritura } from '../privado/repositorio';
import { cambiarRol, reactivarCuenta, suspenderCuenta } from '../usuarios/repositorio';
import { unirConPrivados } from '../privado/indice';
import { puedeLiberarDni, textoDeTelefono } from '../privado/cuenta';
import CorregirTelefono from './usuarios/CorregirTelefono';
import LiberarDni from './usuarios/LiberarDni';

const Usuarios = () => {
  const [usuarios, setUsuarios] = useState([]);
  const [loading, setLoading] = useState(false);
  // Spec 010: DNI y celular viven en users/{uid}/privado/datos. Si esa lectura falla se avisa, no se inventan datos.
  const [privadosFallo, setPrivadosFallo] = useState(false);
  const [search, setSearch] = useState('');
  const [suspendTarget, setSuspendTarget] = useState(null);
  const [motivo, setMotivo] = useState('');
  const [corregir, setCorregir] = useState(null); // vecino cuyo teléfono se corrige (spec 026)
  const [liberar, setLiberar] = useState(null); // vecino cuyo DNI se libera (spec 026)
  const [liberados, setLiberados] = useState([]); // uids a los que se les liberó el DNI en esta sesión

  useEffect(() => {
    fetchUsuarios();
  }, []);

  const fetchUsuarios = async () => {
    setLoading(true);
    try {
      // Perfil público + UNA consulta de grupo a `privado` (no un get por vecino).
      const [querySnapshot, privados] = await Promise.all([
        getDocs(collection(db, "users")),
        leerDatosPrivados().catch((error) => {
          console.error("Error fetching datos privados:", error);
          setPrivadosFallo(true);
          return {};
        }),
      ]);
      const list = [];
      querySnapshot.forEach((doc) => {
        list.push({ id: doc.id, ...doc.data() });
      });
      setUsuarios(unirConPrivados(list, privados));
    } catch (error) {
      console.error("Error fetching users:", error);
      toast.error("Error al cargar usuarios de Firestore");
    } finally {
      setLoading(false);
    }
  };

  const toggleRole = async (userId, roleField, currentVal) => {
    // Quitar un rol corta el acceso del vecino: pide confirmación. Darlo no hace falta.
    if (currentVal) {
      const u = usuarios.find(x => x.id === userId);
      const rolNombre = roleField === 'esVendedor' ? 'vendedor' : roleField === 'esChofer' ? 'chofer' : 'este rol';
      if (!window.confirm(`¿Quitar el rol de ${rolNombre} a ${u?.nombre || 'este vecino'}? Perderá el acceso de inmediato.`)) return;
    }
    try {
      await cambiarRol(userId, roleField, !currentVal); // transacción con su entrada de auditoría (spec 030)
      setUsuarios(usuarios.map(u => u.id === userId ? { ...u, [roleField]: !currentVal } : u));
      toast.success("Rol actualizado con éxito");
    } catch (error) {
      toast.error(mensajeDeEscritura(error));
    }
  };

  const handleSuspender = async (e) => {
    e.preventDefault();
    if (!motivo.trim()) { toast.error("Indica el motivo de la suspensión"); return; }
    const u = suspendTarget;
    try {
      await suspenderCuenta(u.id, motivo.trim()); // transacción: cuenta + aviso + entrada de auditoría (spec 030)
      setUsuarios(usuarios.map(x => x.id === u.id ? { ...x, suspendido: true, motivoSuspension: motivo.trim() } : x));
      toast.success("Cuenta suspendida");
      setSuspendTarget(null);
      setMotivo('');
    } catch (error) {
      toast.error(mensajeDeEscritura(error));
    }
  };

  const reactivar = async (u) => {
    if (!window.confirm(`¿Reactivar la cuenta de ${u.nombre || "este vecino"}?`)) return;
    try {
      await reactivarCuenta(u.id); // transacción: cuenta + aviso + entrada de auditoría (spec 030)
      setUsuarios(usuarios.map(x => x.id === u.id ? { ...x, suspendido: false, motivoSuspension: "" } : x));
      toast.success("Cuenta reactivada");
    } catch (error) {
      toast.error(mensajeDeEscritura(error));
    }
  };

  const filtrados = usuarios.filter(u =>
    (u.nombre || '').toLowerCase().includes(search.toLowerCase()) ||
    (u.telefono || '').includes(search) ||
    (u.dni || '').includes(search)
  );

  // Interruptor de rol con nombre accesible ("Es vendedor: Rosa Quispe").
  const rol = (u, campo, nombre) => (
    <label className="toggle-switch">
      <input
        type="checkbox"
        aria-label={`${nombre}: ${u.nombre || 'vecino sin nombre'}`}
        checked={u[campo] ?? false}
        onChange={() => toggleRole(u.id, campo, u[campo] ?? false)}
      />
      <span className="slider"></span>
    </label>
  );

  return (
    <div>
      <PageHeader title="Vecinos" subtitle="Administra roles, accesos y suspensión de cuentas." />
      <p className="note">
        Los administradores se gestionan con el script <code>set-admin</code> (ver <code>functions/scripts/README.md</code>).
      </p>

      {privadosFallo && (
        <p className="cell-error cell-inline" role="alert">
          <AlertTriangle size={14} aria-hidden="true" /> No se pudieron leer el DNI y el celular de los vecinos. La búsqueda por esos datos no está disponible.
        </p>
      )}

      <div className="search-bar">
        <Search size={20} aria-hidden="true" />
        <input
          type="search"
          aria-label="Buscar vecino por nombre, celular o DNI"
          placeholder="Buscar por nombre, celular o DNI..."
          value={search}
          onChange={(e) => setSearch(e.target.value)}
        />
      </div>

      {loading ? (
        <p className="cell-empty" role="status">Cargando vecinos...</p>
      ) : filtrados.length === 0 ? (
        <div className="card">
          <EmptyState icon={Users} title="No se encontraron vecinos" text="Prueba con otro nombre, celular o DNI." />
        </div>
      ) : (
        <Table caption="Vecinos registrados">
          <thead>
            <tr>
              <th scope="col">Vecino registrado</th>
              <th scope="col">DNI</th>
              <th scope="col">Es vendedor</th>
              <th scope="col">Es chofer</th>
              <th scope="col">Estado / Acciones</th>
            </tr>
          </thead>
          <tbody>
            {filtrados.map(u => (
              <tr key={u.id} className={u.suspendido ? 'row--error' : undefined}>
                <td>
                  <p className="cell-strong cell-inline">
                    {u.nombre || "Vecino sin nombre"}
                    {u.suspendido && <Badge tone="error">Suspendida</Badge>}
                  </p>
                  <p className="cell-muted">Cel: {textoDeTelefono(u.telefono)}</p>
                  {u.suspendido && u.motivoSuspension && (
                    <p className="cell-error cell-inline">
                      <AlertTriangle size={14} aria-hidden="true" /> {u.motivoSuspension}
                    </p>
                  )}
                </td>
                <td>
                  {u.dni || "N/A"}
                  {liberados.includes(u.id) && <p><Badge tone="info">DNI liberado</Badge></p>}
                </td>
                <td>{rol(u, 'esVendedor', 'Es vendedor')}</td>
                <td>{rol(u, 'esChofer', 'Es chofer')}</td>
                <td>
                  <div className="row-actions">
                  {u.suspendido ? (
                    <Button variant="success" icon={CheckCircle} onClick={() => reactivar(u)}>Reactivar</Button>
                  ) : (
                    <Button variant="danger" icon={Ban} onClick={() => { setSuspendTarget(u); setMotivo(''); }}>Suspender</Button>
                  )}
                  <Button variant="secondary" icon={Phone} onClick={() => setCorregir(u)} aria-label={`Corregir teléfono de ${u.nombre || 'este vecino'}`}>Corregir teléfono</Button>
                  {puedeLiberarDni(u) && !liberados.includes(u.id) && (
                    <Button variant="secondary" icon={KeyRound} onClick={() => setLiberar(u)} aria-label={`Liberar DNI de ${u.nombre || 'este vecino'}`}>Liberar DNI</Button>
                  )}
                  </div>
                </td>
              </tr>
            ))}
          </tbody>
        </Table>
      )}

      {corregir && (
        <CorregirTelefono
          key={corregir.id}
          vecino={corregir}
          onCancelar={() => setCorregir(null)}
          onHecho={(telefono) => {
            setUsuarios((lista) => lista.map((x) => (x.id === corregir.id ? { ...x, telefono } : x)));
            toast.success(`Teléfono de ${corregir.nombre || 'el vecino'} corregido (sigue siendo un dato declarado, no verificado).`);
            setCorregir(null);
          }}
        />
      )}

      {liberar && (
        <LiberarDni
          key={liberar.id}
          vecino={liberar}
          nombreDe={(uid) => usuarios.find((x) => x.id === uid)?.nombre || ''}
          onCancelar={() => setLiberar(null)}
          onHecho={() => {
            setLiberados((l) => [...l, liberar.id]);
            toast.success(`DNI ${liberar.dni} liberado. ${liberar.nombre || 'El vecino'} conserva su cuenta.`);
            setLiberar(null);
          }}
        />
      )}

      {suspendTarget && (
        <Modal
          title="Suspender cuenta"
          size="sm"
          onClose={() => setSuspendTarget(null)}
          footer={
            <>
              <Button variant="secondary" onClick={() => setSuspendTarget(null)}>Cancelar</Button>
              <Button variant="danger" icon={Ban} type="submit" form="form-suspension">Confirmar suspensión</Button>
            </>
          }
        >
          <form id="form-suspension" onSubmit={handleSuspender}>
            <p className="cell-muted modal-lead">
              La cuenta de <strong>{suspendTarget.nombre || "este vecino"}</strong> será suspendida y se le notificará el motivo.
            </p>
            <Field label="Motivo de la suspensión">
              <textarea rows="3" value={motivo} onChange={(e) => setMotivo(e.target.value)} placeholder="Ej: Incumplimiento de las normas de la comunidad." required></textarea>
            </Field>
          </form>
        </Modal>
      )}
    </div>
  );
};

export default Usuarios;
