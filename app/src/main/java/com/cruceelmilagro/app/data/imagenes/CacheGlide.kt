package com.cruceelmilagro.app.data.imagenes

import android.content.Context
import android.util.Base64
import com.bumptech.glide.Glide
import com.bumptech.glide.Priority
import com.bumptech.glide.Registry
import com.bumptech.glide.annotation.GlideModule
import com.bumptech.glide.GlideBuilder
import com.bumptech.glide.load.DataSource
import com.bumptech.glide.load.Options
import com.bumptech.glide.load.data.DataFetcher
import com.bumptech.glide.load.engine.cache.InternalCacheDiskCacheFactory
import com.bumptech.glide.load.model.ModelLoader
import com.bumptech.glide.load.model.ModelLoaderFactory
import com.bumptech.glide.load.model.MultiModelLoaderFactory
import com.bumptech.glide.module.AppGlideModule
import com.bumptech.glide.signature.ObjectKey
import com.google.android.gms.tasks.Task
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FirebaseFirestore
import java.io.ByteArrayInputStream
import java.io.InputStream

/**
 * Caché de imágenes en el teléfono (spec 022; decisión 0024). Se reutiliza **Glide** con un `ModelLoader` propio:
 *  - el «modelo» es [ImagenRemota] y su **clave de caché es `ruta#version`** (`ObjectKey`);
 *  - si la clave ya está en el disco del teléfono, Glide **no llama al cargador**: 0 lecturas de Firestore y 0 bytes de red;
 *  - si la versión cambia, la clave es otra y se baja **una sola vez**;
 *  - disco: carpeta `imagenes` de `cacheDir`, **100 MB**, descarta lo menos usado (si el sistema la limpia, se vuelve a bajar).
 * Errores (sin red, sin permiso): Glide deja el marcador de posición y no reintenta en bucle.
 */
@GlideModule
class CruceGlideModule : AppGlideModule() {
    override fun applyOptions(context: Context, builder: GlideBuilder) {
        builder.setDiskCache(InternalCacheDiskCacheFactory(context, "imagenes", TOPE_DISCO_BYTES))
    }

    override fun registerComponents(context: Context, glide: Glide, registry: Registry) {
        registry.prepend(ImagenRemota::class.java, InputStream::class.java, ImagenRemotaLoader.Factory())
    }

    // Sin análisis del manifiesto (más rápido y sin sorpresas con R8)
    override fun isManifestParsingEnabled(): Boolean = false

    companion object {
        const val TOPE_DISCO_BYTES = 100L * 1024 * 1024
    }
}

internal class ImagenRemotaLoader : ModelLoader<ImagenRemota, InputStream> {
    override fun buildLoadData(model: ImagenRemota, width: Int, height: Int, options: Options): ModelLoader.LoadData<InputStream> =
        ModelLoader.LoadData(ObjectKey(model.clave), FetcherFirestore(model))

    override fun handles(model: ImagenRemota): Boolean = true

    class Factory : ModelLoaderFactory<ImagenRemota, InputStream> {
        override fun build(multiFactory: MultiModelLoaderFactory): ModelLoader<ImagenRemota, InputStream> = ImagenRemotaLoader()
        override fun teardown() = Unit
    }
}

/** Lee **un** subdocumento (`{version, data}`) y entrega los bytes de la imagen. Se cancela con la vista. */
internal class FetcherFirestore(private val modelo: ImagenRemota) : DataFetcher<InputStream> {
    @Volatile private var cancelado = false
    private var tarea: Task<DocumentSnapshot>? = null

    override fun loadData(priority: Priority, callback: DataFetcher.DataCallback<in InputStream>) {
        tarea = FirebaseFirestore.getInstance().document(modelo.ruta).get()
            .addOnSuccessListener { doc ->
                if (cancelado) return@addOnSuccessListener
                val data = doc.getString("data")
                if (data.isNullOrEmpty()) {
                    callback.onLoadFailed(IllegalStateException("Sin imagen en ${modelo.ruta}"))
                    return@addOnSuccessListener
                }
                try {
                    val limpio = if (data.contains(",")) data.substringAfter(",") else data   // por si alguien guardó el prefijo `data:image/…;base64,`
                    callback.onDataReady(ByteArrayInputStream(Base64.decode(limpio, Base64.DEFAULT)))
                } catch (e: IllegalArgumentException) {
                    callback.onLoadFailed(e)
                }
            }
            .addOnFailureListener { e -> if (!cancelado) callback.onLoadFailed(e) }
    }

    override fun cleanup() = Unit
    override fun cancel() { cancelado = true }
    override fun getDataClass(): Class<InputStream> = InputStream::class.java
    override fun getDataSource(): DataSource = DataSource.REMOTE
}
