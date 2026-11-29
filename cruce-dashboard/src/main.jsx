import React from 'react'
import ReactDOM from 'react-dom/client'
import App from './App.jsx'
import ConfigError from './ConfigError.jsx'
import { configFaltante } from './firebase/config'
import './index.css'

ReactDOM.createRoot(document.getElementById('root')).render(
  <React.StrictMode>
    {configFaltante.length > 0 ? <ConfigError faltantes={configFaltante} /> : <App />}
  </React.StrictMode>,
)
