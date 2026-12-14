package app.nimbeat.library

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import java.io.File
import java.security.MessageDigest

/** Portadas de los álbumes: archivos JPEG de hasta 1000 px en el almacenamiento de la app, nombrados por su contenido. */
class ArtStore(context: Context) {
    private val dir = File(context.filesDir, "art").apply { mkdirs() }

    /** Guarda la imagen (reducida si es grande) y devuelve su ruta; null si no es una imagen. */
    @Synchronized fun save(bytes: ByteArray): String? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        val name = MessageDigest.getInstance("SHA-1").digest(bytes).joinToString("") { "%02x".format(it) } + ".jpg"
        val file = File(dir, name)
        if (file.exists()) return file.path
        var sample = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= MAX) sample *= 2
        val decoded = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample }) ?: return null
        val scale = MAX.toFloat() / maxOf(decoded.width, decoded.height)
        val bmp = if (scale < 1f) Bitmap.createScaledBitmap(decoded, (decoded.width * scale).toInt(), (decoded.height * scale).toInt(), true) else decoded
        val tmp = File(dir, "$name.tmp")
        tmp.outputStream().use { bmp.compress(Bitmap.CompressFormat.JPEG, 90, it) }
        if (bmp !== decoded) bmp.recycle()
        decoded.recycle()
        tmp.renameTo(file)
        return file.path
    }

    /** Borra las portadas que ya no usa ningún álbum. */
    fun prune(used: Collection<String>) {
        val keep = used.toHashSet()
        dir.listFiles()?.forEach { if (it.path !in keep) it.delete() }
    }

    private companion object { const val MAX = 1000 }
}
