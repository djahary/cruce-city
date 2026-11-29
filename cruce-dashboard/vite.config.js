import { defineConfig } from 'vite'
import react from '@vitejs/plugin-react'

// https://vite.dev/config/
export default defineConfig({
  plugins: [react()],
  // La vista previa de Versiones lee los textos de la app de Android (app/src/main/res/values/strings.xml, solo lectura, spec 024):
  // el servidor de desarrollo solo debe poder servir esa carpeta (y el propio panel), que está fuera de cruce-dashboard.
  server: { fs: { allow: ['.', '../app/src/main/res/values'] } },
  build: {
    rolldownOptions: {
      output: {
        // Firebase y React van en archivos aparte: se descargan una vez y el navegador los guarda.
        codeSplitting: {
          groups: [
            { name: 'firebase', test: /node_modules[\/](@firebase|firebase)[\/]/ },
            { name: 'react', test: /node_modules[\/](react|react-dom|react-router|react-router-dom|scheduler)[\/]/ },
          ],
        },
      },
    },
  },
})
