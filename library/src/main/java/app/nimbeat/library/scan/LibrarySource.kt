package app.nimbeat.library.scan

import app.nimbeat.library.tags.RangeReader

/** Un archivo de una fuente: dónde está, cómo abrirlo y una revisión que cambia si el archivo cambia (D-42). */
data class SourceFile(val location: String, val uri: String, val path: String, val size: Long, val rev: String) {
    val folder: String get() = path.substringBeforeLast('/', "")
    val name: String get() = path.substringAfterLast('/')
    val extension: String get() = name.substringAfterLast('.', "").lowercase()
}

class Listing(val audio: List<SourceFile>, val images: List<SourceFile>)

/** Lo que el escaneo necesita de una fuente (carpeta del teléfono, Dropbox…). */
interface LibrarySource {
    /** Archivos en paralelo al leer etiquetas: 1-2 en disco, varios en la nube (cada lectura es sobre todo espera). */
    val concurrency: Int

    /** Lista todo, informando cuántos archivos lleva encontrados. */
    suspend fun list(onFound: (Int) -> Unit): Listing

    /** Abre el archivo para leer por partes (las etiquetas). */
    suspend fun <T> open(file: SourceFile, block: suspend (RangeReader) -> T): T

    /** Una imagen entera (portada de la carpeta), o null si no se puede o pesa más de [max]. */
    suspend fun image(file: SourceFile, max: Int): ByteArray?

    /** Un resumen de lo que costó el escaneo (pedidos, datos), o null si no aplica. */
    fun stats(): String? = null

    companion object {
        val AUDIO = setOf(
            "flac", "wav", "w64", "aif", "aiff", "aifc", "ape", "wv", "tta", "mp3", "aac", "m4a", "mp4", "alac",
            "opus", "ogg", "oga", "mka", "dsf", "dff",
        )
        val IMAGES = setOf("jpg", "jpeg", "png", "webp")
    }
}
