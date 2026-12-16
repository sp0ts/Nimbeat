package app.nimbeat.engine

/**
 * Convierte una descarga a una calidad más liviana (D-148), en el teléfono: Intermedia (FLAC 16 bits a 44,1 o 48 kHz,
 * con dither; DSD pasa a FLAC 24/88,2) o Bajo espacio (Opus 160 kbps a 48 kHz). No usa el motor de reproducción.
 * Un objeto por conversión; [cancel] y [progress] se pueden llamar desde otro hilo mientras [run] trabaja.
 */
class Transcoder : AutoCloseable {
    private var handle = nativeNew()

    /**
     * Convierte el archivo abierto en [fd] (sigue siendo de quien llama) a [out]. [tags]: etiquetas a escribir
     * (TITLE, ARTIST…). Devuelve el JSON del resultado ({"format","rate","bits","kbps","seconds","size"}) o {"error":…};
     * si falla no deja [out].
     */
    fun run(fd: Int, out: String, target: Int, tags: Map<String, String>): String {
        val flat = tags.flatMap { listOf(it.key, it.value) }.toTypedArray()
        return nativeRun(handle, fd, out, target, flat)
    }

    fun cancel() { if (handle != 0L) nativeCancel(handle) }

    /** De 0 a 1. */
    fun progress(): Double = if (handle != 0L) nativeProgress(handle) else 0.0

    override fun close() {
        if (handle != 0L) { nativeFree(handle); handle = 0L }
    }

    companion object {
        init { System.loadLibrary("nimbeat_engine") }
        const val FLAC16 = 1
        const val OPUS160 = 2

        @JvmStatic private external fun nativeNew(): Long
        @JvmStatic private external fun nativeCancel(h: Long)
        @JvmStatic private external fun nativeProgress(h: Long): Double
        @JvmStatic private external fun nativeFree(h: Long)
        @JvmStatic private external fun nativeRun(h: Long, fd: Int, out: String, target: Int, tags: Array<String>): String
    }
}
