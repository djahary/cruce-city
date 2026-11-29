// Se muestra cuando falta la configuración de Firebase (.env.local). Estilos mínimos y sin
// colores propios: usa las variables del tema si existen y valores del sistema si no.
const ConfigError = ({ faltantes }) => (
  <main
    role="alert"
    style={{ maxWidth: 560, margin: '10vh auto', padding: 24, font: '16px/1.5 system-ui, sans-serif' }}
  >
    <h1 style={{ fontSize: '1.5rem', marginBottom: 12 }}>Falta la configuración del panel</h1>
    <p>
      No se encontró el archivo <code>.env.local</code> con los datos de Firebase. Copia{' '}
      <code>.env.example</code> como <code>.env.local</code>, completa los valores y vuelve a iniciar el panel
      (<code>npm run dev</code>).
    </p>
    <p style={{ marginTop: 12 }}>Variables que faltan:</p>
    <ul style={{ margin: '8px 0 0 24px' }}>
      {faltantes.map((n) => (
        <li key={n}><code>{n}</code></li>
      ))}
    </ul>
  </main>
);

export default ConfigError;
