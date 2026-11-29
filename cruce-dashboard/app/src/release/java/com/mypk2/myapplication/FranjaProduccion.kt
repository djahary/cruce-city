package com.mypk2.myapplication

import androidx.compose.runtime.Composable

/** Versión de `release`: solo muestra el contenido. La franja «Conectado a PRODUCCIÓN» existe únicamente en `debug`. */
@Composable
fun FranjaProduccion(contenido: @Composable () -> Unit) = contenido()
