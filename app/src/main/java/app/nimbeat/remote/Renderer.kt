package app.nimbeat.remote

/** Un equipo de la red donde Nimbeat puede reproducir (fase 4, D-124). */
data class RemoteDevice(val id: String, val name: String, val kind: Kind, val model: String = "") {
    enum class Kind(val label: String) { CAST("Chromecast"), DLNA("DLNA") }
}

/** Una canción lista para un equipo: la dirección de donde la lee y lo que se le muestra. */
data class RemoteItem(
    val key: Long, val url: String, val mime: String, val title: String, val artist: String?, val album: String?,
    val artUrl: String?, val seconds: Double,
    /** Cómo se entrega, para la ruta de señal. */
    val delivery: Delivery,
) {
    sealed class Delivery {
        /** El archivo tal cual, desde el teléfono. */
        data object Original : Delivery()
        /** El archivo tal cual, que el equipo lee directo de la nube. */
        data object Direct : Delivery()
        /** Convertido por Nimbeat. */
        data class Converted(val container: Formats.Container, val sampleRate: Int, val bits: Int, val reason: String, val detail: String) : Delivery()
    }
}

enum class RemoteState { PLAYING, PAUSED, BUFFERING, STOPPED, ENDED, NO_MEDIA, ERROR }

data class RemoteStatus(
    val state: RemoteState, val position: Double, val duration: Double,
    /** Lo que suena (la dirección), si el equipo lo informa: así se sabe cuándo pasó solo a la siguiente. */
    val currentUrl: String?,
    val volume: Float? = null, val error: String? = null,
)

/** Lo que Nimbeat le pide a un equipo. Todo se llama desde el hilo principal. */
interface Renderer {
    val device: RemoteDevice
    val caps: Formats.Caps
    /** Acepta la canción siguiente por adelantado (gapless o casi). */
    val supportsNext: Boolean
    /** Se puede manejar el volumen del equipo desde Nimbeat. */
    val hasVolume: Boolean

    suspend fun load(item: RemoteItem, at: Double)
    /** La siguiente (o ninguna). Sin [supportsNext] no hace nada. */
    suspend fun setNext(item: RemoteItem?)
    suspend fun play()
    suspend fun pause()
    suspend fun seek(seconds: Double)
    suspend fun stop()
    suspend fun setVolume(v: Float)
    suspend fun status(): RemoteStatus
    fun release()
}

class RemoteException(message: String) : Exception(message)
