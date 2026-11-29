package com.cruceelmilagro.app.data

/** Enlaces externos de la app (specs 024 y 026). Un solo sitio: si cambia la página publicada, se cambia aquí. */
object Enlaces {
    /**
     * Página de descarga con la guía de instalación y de Play Protect (la abre «Cómo instalar» en la actualización obligatoria).
     * **No verificado:** la página aún no está publicada (la publica el dueño; Admin web prepara su contenido).
     */
    const val GUIA_INSTALACION = "https://djahary.github.io/cruce-city/"

    /**
     * Política de privacidad completa (`docs/privacidad.html` de la página publicada). Es la **única fuente** del texto largo:
     * la app solo muestra el resumen junto a la casilla. **No verificado:** la página aún no existe (🔒 dueño y Admin web).
     */
    const val POLITICA_PRIVACIDAD = GUIA_INSTALACION + "privacidad.html"

    /** Correo para ver, corregir o borrar los datos (derechos ARCO; decisión 0028). Lo muestra la cuenta suspendida que pide su baja. */
    const val CORREO_PRIVACIDAD = "crucecity@gmail.com"
}
