package app.nimbeat.engine

import org.json.JSONObject

/**
 * Prueba de la salida directa del teléfono (D-137): abre una salida de Android con AUDIO_OUTPUT_FLAG_DIRECT llamando a la
 * clase nativa del sistema (privada; solo Android 9 a 11) y hace sonar un tono. Sirve para saber si el Quad DAC de LG
 * (G7, V50) puede recibir el audio sin pasar por el mezclador de Android. Una prueba a la vez.
 */
/**
 * Frecuencias de la salida directa del teléfono (D-138): las del Quad DAC del G7 en 24 bit (audio_output_policy.conf,
 * direct_pcm_24). Fuera del objeto para no cargar el motor nativo al leerlas.
 */
val DIRECT_RATES: IntArray = intArrayOf(44_100, 48_000, 88_200, 96_000, 176_400, 192_000, 352_800, 384_000)

object DirectProbe {
    init { System.loadLibrary("nimbeat_engine") }

    const val FORMAT_16 = 0x1
    const val FORMAT_32 = 0x3
    const val FORMAT_8_24 = 0x4
    const val FORMAT_FLOAT = 0x5
    const val FORMAT_24_PACKED = 0x6
    const val FLAG_NONE = 0
    const val FLAG_DIRECT = 0x1
    const val FLAG_FAST = 0x4
    const val FLAG_DEEP_BUFFER = 0x8

    /** Qué funciones del sistema se encontraron: {"ready", "sdk", "client", "utils", "set", "error"}. */
    fun symbols(): JSONObject = JSONObject(nativeSymbols())

    /**
     * Las salidas del mezclador de música (búfer grande y rápida): {"deep": {...}, "fast": {...}} con "output" y
     * "outputRate". Una salida que no es ninguna de estas y corre a la frecuencia pedida es directa.
     */
    fun mixers(): JSONObject = JSONObject(nativeMixers())

    /** Abre la salida (sin sonar): {"ok", "status", "out": {"output", "outputRate", "outputFrames", "latencyMs"}}. */
    fun open(rate: Int, format: Int, flags: Int): JSONObject = JSONObject(nativeOpen(rate, format, flags))

    /** Empieza el tono. 0 si arrancó; si no, el código de error de Android. */
    fun start(): Int = nativeStart()

    /** {"open", "running", "frames", "writeError", "out", "routedDevice"}. */
    fun status(): JSONObject = JSONObject(nativeStatus())

    /** Detiene y suelta la salida. */
    fun close() = nativeClose()

    /** Propiedad del sistema (solo lectura); vacío si no existe o no se puede leer. */
    fun property(name: String): String = nativeProperty(name)

    @JvmStatic private external fun nativeSymbols(): String
    @JvmStatic private external fun nativeMixers(): String
    @JvmStatic private external fun nativeOpen(rate: Int, format: Int, flags: Int): String
    @JvmStatic private external fun nativeStart(): Int
    @JvmStatic private external fun nativeStatus(): String
    @JvmStatic private external fun nativeClose()
    @JvmStatic private external fun nativeProperty(name: String): String
}
