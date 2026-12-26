package app.nimbeat.engine

import java.nio.ByteBuffer

/**
 * Puente con el motor nativo (C++): abrir un archivo, preparar el formato de cable y enviarlo por
 * USB directo (exclusivo) o por AAudio (salida de Android). Los informes vuelven como JSON.
 */
class NativeEngine : AutoCloseable {
    private var handle: Long = nativeCreate()

    fun openFile(fd: Int, trackId: Int = 0): String = nativeOpenFile(handle, fd, trackId)
    /** Pista siguiente para encadenar sin pausa. JSON con su formato y "gapless". */
    fun setNext(fd: Int, trackId: Int): String = nativeSetNext(handle, fd, trackId)
    fun clearNext() = nativeClearNext(handle)
    /**
     * Cambia (fd >= 0) o quita (fd < 0) la pista siguiente solo si el decodificador sigue en [ifDecoding]: para editar
     * la cola mientras suena. Si ya empezó a leer la siguiente devuelve {"error":"taken"} y no cambia nada.
     */
    fun replaceNext(fd: Int, trackId: Int, ifDecoding: Int): String = nativeReplaceNext(handle, fd, trackId, ifDecoding)
    /** Tras terminar en un cambio de formato: la siguiente pasa a ser la actual. Después: prepare + salida. */
    fun advance(): String = nativeAdvance(handle)
    /** Cambia de pista sin cerrar la salida si el formato cabe ("gapless", con "signal": ver [prepare]); si no, "restart". */
    fun jump(fd: Int, trackId: Int): String = nativeJump(handle, fd, trackId)
    /**
     * false: esa pista ya no se puede mover y hay que abrirla de nuevo. Sonando no espera a que se encuentre el punto, y manda el último
     * salto: hasta que se oye, [stats] ya da la posición pedida. Antes de [prepare] sí lee el archivo.
     */
    fun seek(trackId: Int, seconds: Double): Boolean = nativeSeek(handle, trackId, seconds)
    fun setPaused(paused: Boolean) = nativeSetPaused(handle, paused)
    /**
     * Arranca el decodificador para la salida que se va a abrir. [rates]: frecuencias que acepta (vacío = cualquiera;
     * si la del archivo no está, el motor remuestrea con soxr). [dsdToPcm]: el DSD se convierte a PCM. El JSON trae el
     * formato de cable y "signal": qué le hace el motor a esta pista (frecuencias, bits, conversión, ganancia y motivos;
     * los campos están en `Engine::signalJson`). [stats] trae lo mismo, en "heard", de la pista que se oye (D-291).
     */
    fun prepare(dsdMode: DsdMode, rates: IntArray = IntArray(0), dsdToPcm: Boolean = false): String =
        nativePrepare(handle, dsdMode.code, rates, dsdToPcm)
    /**
     * Lo mismo para el DAC de [usbAttach], antes de [usbStart] (D-292): elige frecuencia y bits juntos entre los formatos que
     * ofrece. Una pista sin pérdida que no cabe solo pierde bits, con dither, si [reduceBits]; si no, el JSON trae "error" y
     * por qué, con datos ("reason", "needBits", "hereBits", "offers": ver `Engine::refusalJson`). [altOverride]: el mismo que se
     * le dará a [usbStart]. [processed]: Nimbeat va a cambiar las muestras (volumen, ecualizador, ReplayGain), así que el DAC se
     * abre con 24 bits o más si los ofrece a esa frecuencia, aunque la canción sea de 16 (D-341). Vale hasta la próxima apertura.
     */
    fun prepareUsb(dsdMode: DsdMode, dsdToPcm: Boolean = false, reduceBits: Boolean = false, altOverride: Int = -1, processed: Boolean = false): String =
        nativePrepareUsb(handle, dsdMode.code, dsdToPcm, reduceBits, altOverride, processed)
    /** Volumen por software, ganancia lineal 0..1 (1 = sin tocar la señal). */
    fun setVolume(gain: Double) = nativeSetVolume(handle, gain)
    /**
     * Callar del todo sin pausar (D-295): PCM en ceros exactos tras 10 ms; DoP y DSD nativo, con su silencio. No manda nada al DAC.
     * Uso: `setMuted(barra == 0f)` con el volumen en el DAC o fijo, también en DSD, además de la orden de volumen de siempre; y
     * `setMuted(false)` al subir la barra (**después** de que el DAC acepte el volumen nuevo) y al pasar a una salida cuyo volumen
     * no es la barra de Nimbeat. Vale enseguida, en cualquier momento y sin esperar; se conserva al cambiar de canción o de salida.
     */
    fun setMuted(muted: Boolean) = nativeSetMuted(handle, muted)
    /** Ecualizador, crossfeed y balance: [eqOn, preampDb, balance, crossfeed, bandas, (tipo, Hz, dB, Q)…]. */
    fun setDsp(config: DoubleArray) = nativeSetDsp(handle, config)
    /** ReplayGain: modo 0 apagado, 1 pista, 2 álbum. */
    fun setReplayGain(mode: Int, untaggedDb: Double, preventClip: Boolean) = nativeSetReplayGain(handle, mode, untaggedDb, preventClip)
    /** Volumen del DAC por USB: {"available", "minDb", "maxDb", "resDb", "currentDb"}. */
    fun usbVolume(): String = nativeUsbVolume(handle)
    /** [connection]: la de [usbAttach]. Si ya hay otro DAC abierto, no se le manda nada. false: el DAC no aceptó la orden. */
    fun usbSetVolume(db: Double, connection: Int): Boolean = nativeUsbSetVolume(handle, db, connection)
    /** Informe del DAC, con "connection": el número de esta conexión. */
    fun usbAttach(fd: Int, rawDescriptors: ByteArray): String = nativeUsbAttach(handle, fd, rawDescriptors)
    fun usbDetach() = nativeUsbDetach(handle)
    /** Abre la salida. "error" con "reason":"stopped": se llamó a [stop] mientras abría, no es un fallo del DAC (D-293). */
    fun usbStart(altOverride: Int = -1): String = nativeUsbStart(handle, altOverride)
    /** Reloj del DAC a mano (avanzado). sourceId < 0: automático. Devuelve el informe del DAC actualizado. */
    fun usbSetClock(sourceId: Int): String = nativeUsbSetClock(handle, sourceId)
    /** Salida de Android por AAudio. deviceId 0 = la que elija el sistema. */
    fun androidStart(deviceId: Int, container: Container): String = nativeAndroidStart(handle, deviceId, container.code)
    /**
     * Salida directa del teléfono (D-138; Quad DAC de LG, Android 9 a 11), PCM 24 bit a la frecuencia del cable. Si no se
     * puede: {"error", "reason"} con reason "unavailable", "busy" (otra app la tiene o hay un efecto activo), "rate" o
     * "rejected". Sus estadísticas salen en stats() como "android" con "direct":true.
     */
    fun directStart(): String = nativeDirectStart(handle)
    fun stop() = nativeStop(handle)
    fun readWire(buffer: ByteBuffer, maxBytes: Int, container: Container): Int =
        nativeReadWire(handle, buffer, maxBytes, container.code)
    fun stats(): String = nativeStats(handle)

    /** Devuelve el DAC al driver de audio del sistema. Llamar después de soltar las interfaces y antes de cerrar la conexión. */
    fun usbReconnectKernel(fd: Int, interfaces: IntArray): String = nativeUsbReconnectKernel(fd, interfaces)

    override fun close() {
        if (handle != 0L) {
            nativeDestroy(handle)
            handle = 0L
        }
    }

    enum class DsdMode(val code: Int) { DOP(0), NATIVE_MSB_FIRST(1), NATIVE_LSB_FIRST(2) }
    enum class Container(val code: Int, val bytes: Int) { S16(2, 2), S24_PACKED(3, 3), S32(4, 4), FLOAT(5, 4) }

    private companion object {
        init { System.loadLibrary("nimbeat_engine") }
        @JvmStatic external fun nativeCreate(): Long
        @JvmStatic external fun nativeDestroy(h: Long)
        @JvmStatic external fun nativeOpenFile(h: Long, fd: Int, trackId: Int): String
        @JvmStatic external fun nativeSetNext(h: Long, fd: Int, trackId: Int): String
        @JvmStatic external fun nativeClearNext(h: Long)
        @JvmStatic external fun nativeReplaceNext(h: Long, fd: Int, trackId: Int, ifDecoding: Int): String
        @JvmStatic external fun nativeAdvance(h: Long): String
        @JvmStatic external fun nativeJump(h: Long, fd: Int, trackId: Int): String
        @JvmStatic external fun nativeSeek(h: Long, trackId: Int, seconds: Double): Boolean
        @JvmStatic external fun nativeSetPaused(h: Long, paused: Boolean)
        @JvmStatic external fun nativePrepare(h: Long, dsdMode: Int, rates: IntArray, dsdToPcm: Boolean): String
        @JvmStatic external fun nativePrepareUsb(h: Long, dsdMode: Int, dsdToPcm: Boolean, reduceBits: Boolean, altOverride: Int, processed: Boolean): String
        @JvmStatic external fun nativeSetVolume(h: Long, gain: Double)
        @JvmStatic external fun nativeSetMuted(h: Long, muted: Boolean)
        @JvmStatic external fun nativeSetDsp(h: Long, config: DoubleArray)
        @JvmStatic external fun nativeSetReplayGain(h: Long, mode: Int, untaggedDb: Double, preventClip: Boolean)
        @JvmStatic external fun nativeUsbVolume(h: Long): String
        @JvmStatic external fun nativeUsbSetVolume(h: Long, db: Double, connection: Int): Boolean
        @JvmStatic external fun nativeUsbAttach(h: Long, fd: Int, desc: ByteArray): String
        @JvmStatic external fun nativeUsbDetach(h: Long)
        @JvmStatic external fun nativeUsbStart(h: Long, alt: Int): String
        @JvmStatic external fun nativeUsbSetClock(h: Long, sourceId: Int): String
        @JvmStatic external fun nativeStop(h: Long)
        @JvmStatic external fun nativeAndroidStart(h: Long, deviceId: Int, container: Int): String
        @JvmStatic external fun nativeDirectStart(h: Long): String
        @JvmStatic external fun nativeReadWire(h: Long, buf: ByteBuffer, max: Int, container: Int): Int
        @JvmStatic external fun nativeStats(h: Long): String
        @JvmStatic external fun nativeUsbReconnectKernel(fd: Int, interfaces: IntArray): String
    }
}
