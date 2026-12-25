package com.francisco.aod

import android.content.Context
import android.graphics.ImageDecoder
import android.graphics.drawable.AnimatedImageDrawable
import android.graphics.drawable.Drawable
import android.net.Uri
import java.io.File
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Guarda una copia de la imagen o GIF elegido dentro de la app
 * (así sigue funcionando aunque muevas o borres el original).
 */
object ImageStore {
    private const val MAX_BYTES = 20L * 1024 * 1024 // 20 MB

    fun file(context: Context) = File(context.filesDir, "imagen_aod")

    fun hasImage(context: Context) = file(context).let { it.exists() && it.length() > 0 }

    /** Copia la imagen elegida. Devuelve un mensaje de error o null si salió bien. */
    fun save(context: Context, uri: Uri): String? {
        return try {
            val tmp = File(context.filesDir, "imagen_aod.tmp")
            context.contentResolver.openInputStream(uri).use { input ->
                if (input == null) return "No se pudo abrir la imagen"
                tmp.outputStream().use { out ->
                    val buf = ByteArray(64 * 1024)
                    var total = 0L
                    while (true) {
                        val n = input.read(buf)
                        if (n < 0) break
                        total += n
                        if (total > MAX_BYTES) {
                            tmp.delete()
                            return "La imagen pesa más de 20 MB. Elige una más ligera."
                        }
                        out.write(buf, 0, n)
                    }
                }
            }
            // Comprobar que se puede leer antes de reemplazar la anterior.
            if (load(context, 200, false, tmp) == null) {
                tmp.delete()
                return "Ese archivo no es una imagen compatible"
            }
            tmp.renameTo(file(context))
            null
        } catch (e: Exception) {
            "No se pudo guardar la imagen: ${e.message}"
        }
    }

    fun delete(context: Context) {
        file(context).delete()
    }

    /**
     * Lee la imagen reducida a [maxPx] píxeles por lado.
     * Los GIF y WebP animados regresan como AnimatedImageDrawable (ya en marcha si [animate]).
     */
    fun load(
        context: Context,
        maxPx: Int,
        animate: Boolean,
        source: File = file(context)
    ): Drawable? {
        if (!source.exists()) return null
        return try {
            val src = ImageDecoder.createSource(source)
            val d = ImageDecoder.decodeDrawable(src) { decoder, info, _ ->
                val w = info.size.width
                val h = info.size.height
                val biggest = max(w, h)
                if (biggest > maxPx) {
                    val s = maxPx.toFloat() / biggest
                    decoder.setTargetSize(
                        (w * s).roundToInt().coerceAtLeast(1),
                        (h * s).roundToInt().coerceAtLeast(1)
                    )
                }
            }
            if (d is AnimatedImageDrawable) {
                d.repeatCount = AnimatedImageDrawable.REPEAT_INFINITE
                if (animate) d.start()
            }
            d
        } catch (_: Exception) {
            null
        }
    }
}
