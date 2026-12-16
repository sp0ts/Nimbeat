package app.nimbeat.lab

import android.annotation.SuppressLint
import android.content.Context
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioMixerAttributes
import android.media.AudioTrack
import android.os.Build
import app.nimbeat.engine.NativeEngine
import org.json.JSONObject
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.concurrent.thread

/**
 * Salida por el sistema de audio de Android (AudioTrack).
 * Con bitPerfect=true y Android 14+, pide al sistema el modo de mezclador bit-perfect para el dispositivo elegido.
 */
class AndroidOutput(private val context: Context, private val engine: NativeEngine) {
    private val am = context.getSystemService(AudioManager::class.java)
    private var track: AudioTrack? = null
    private var worker: Thread? = null
    @Volatile private var running = false
    private var mixerDevice: AudioDeviceInfo? = null
    private val attrs = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_MEDIA)
        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
        .build()

    fun outputs(): List<AudioDeviceInfo> = am.getDevices(AudioManager.GET_DEVICES_OUTPUTS).toList()

    /** Arranca la reproducción. Devuelve un informe de lo que el sistema aceptó realmente. */
    @SuppressLint("NewApi")
    fun start(wire: JSONObject, device: AudioDeviceInfo?, bitPerfect: Boolean, onEnd: () -> Unit): JSONObject {
        stop()
        val report = JSONObject()
        val rate = wire.getInt("sampleRate")
        val channels = wire.getInt("channels")
        val bits = wire.getInt("validBits")
        val container = when {
            bits <= 16 -> NativeEngine.Container.S16
            bits <= 24 && Build.VERSION.SDK_INT >= 31 -> NativeEngine.Container.S24_PACKED
            bits <= 24 -> NativeEngine.Container.FLOAT   // exacto hasta 24 bits
            Build.VERSION.SDK_INT >= 31 -> NativeEngine.Container.S32
            else -> NativeEngine.Container.FLOAT
        }
        val encoding = when (container) {
            NativeEngine.Container.S16 -> AudioFormat.ENCODING_PCM_16BIT
            NativeEngine.Container.S24_PACKED -> AudioFormat.ENCODING_PCM_24BIT_PACKED
            NativeEngine.Container.S32 -> AudioFormat.ENCODING_PCM_32BIT
            NativeEngine.Container.FLOAT -> AudioFormat.ENCODING_PCM_FLOAT
        }
        val mask = if (channels == 1) AudioFormat.CHANNEL_OUT_MONO else AudioFormat.CHANNEL_OUT_STEREO
        val format = AudioFormat.Builder().setSampleRate(rate).setEncoding(encoding).setChannelMask(mask).build()
        report.put("requested", "${rate} Hz · ${channels} ch · ${container.name}")
        if (bits > 24 && container == NativeEngine.Container.FLOAT) {
            report.put("warning", "Este Android (API ${Build.VERSION.SDK_INT}) no acepta PCM de 32 bits en AudioTrack: " +
                "se envía en float y solo llegan 24 bits. No es bit-perfect.")
        }

        if (Build.VERSION.SDK_INT < 34) {
            report.put("mezclador", "No se puede elegir: requiere Android 14 (este equipo tiene ${Build.VERSION.SDK_INT})")
        } else if (device == null) {
            report.put("mezclador", "Elige un dispositivo de salida")
        } else {
            val supported = am.getSupportedMixerAttributes(device)
            report.put("mixerAttributesSupported", mixerSummary(supported))
            val sameShape = supported.filter { it.format.sampleRate == rate && it.format.channelCount == channels }
            val bp = sameShape.filter { it.mixerBehavior == AudioMixerAttributes.MIXER_BEHAVIOR_BIT_PERFECT }
            val normal = sameShape.filter { it.mixerBehavior != AudioMixerAttributes.MIXER_BEHAVIOR_BIT_PERFECT }
            // Modo bit-perfect: solo vale el mezclador bit-perfect con el mismo formato.
            // Modo compartido: el mismo formato o, si no está, la misma frecuencia con más bits (sin pérdida).
            val pick = if (bitPerfect) bp.firstOrNull { it.format.encoding == encoding }
            else normal.firstOrNull { it.format.encoding == encoding }
                ?: normal.filter { encodingBits(it.format.encoding) >= bits }.minByOrNull { encodingBits(it.format.encoding) }
            when {
                pick != null -> {
                    val ok = am.setPreferredMixerAttributes(attrs, device, pick)
                    mixerDevice = device
                    report.put("mezclador", when {
                        !ok -> "El sistema rechazó la solicitud de ${describe(pick)}"
                        bitPerfect -> "Bit-perfect solicitado (D-73): ${describe(pick)}"
                        else -> "Sin remuestreo solicitado (no bit-perfect): ${describe(pick)}"
                    })
                }
                bitPerfect && supported.none { it.mixerBehavior == AudioMixerAttributes.MIXER_BEHAVIOR_BIT_PERFECT } ->
                    report.put("mezclador", "No disponible: ${deviceName(device)} no ofrece mezclador bit-perfect en este equipo " +
                        "(solo \"normal\"). Android mezcla y puede remuestrear: no es bit-perfect.")
                else -> report.put("mezclador",
                    "Android no ofrece ${rate} Hz ${encodingName(encoding)} para este dispositivo: va a remuestrear.")
            }
        }

        val minBuf = AudioTrack.getMinBufferSize(rate, mask, encoding)
        if (minBuf <= 0) {
            report.put("error", "Android no acepta este formato (${rate} Hz, ${container.name})")
            return report
        }
        val t = try {
            AudioTrack.Builder()
                .setAudioAttributes(attrs)
                .setAudioFormat(format)
                .setBufferSizeInBytes(minBuf * 4)
                .setTransferMode(AudioTrack.MODE_STREAM)
                .build()
        } catch (e: Exception) {
            report.put("error", "AudioTrack: ${e.message}")
            return report
        }
        if (device != null) t.preferredDevice = device
        track = t
        t.play()
        running = true
        val chunk = (minBuf / (container.bytes * channels)).coerceAtLeast(256) * container.bytes * channels
        val buf = ByteBuffer.allocateDirect(chunk).order(ByteOrder.nativeOrder())
        worker = thread(name = "nimbeat-audiotrack", priority = Thread.MAX_PRIORITY) {
            android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_URGENT_AUDIO)
            while (running) {
                buf.clear()
                val n = engine.readWire(buf, chunk, container)
                if (n < 0) break
                if (n == 0) continue
                buf.limit(n)
                var off = 0
                while (off < n && running) {
                    val w = t.write(buf, n - off, AudioTrack.WRITE_BLOCKING)
                    if (w <= 0) break
                    off += w
                }
            }
            if (running) {
                running = false
                onEnd()
            }
        }
        Thread.sleep(300)
        report.put("trackSampleRate", t.sampleRate)
        report.put("trackEncoding", encodingName(t.audioFormat))
        report.put("routedDevice", t.routedDevice?.let { deviceName(it) } ?: "desconocido")
        if (Build.VERSION.SDK_INT >= 34 && device != null) {
            report.put("activeMixer", am.getPreferredMixerAttributes(attrs, device)?.let { describe(it) } ?: "ninguno")
        }
        return report
    }

    fun stats(): JSONObject = JSONObject().apply {
        track?.let {
            put("underruns", it.underrunCount)
            put("routedDevice", it.routedDevice?.let { d -> deviceName(d) } ?: "desconocido")
        }
    }

    @SuppressLint("NewApi")
    fun stop() {
        running = false
        worker?.join(1000)
        worker = null
        track?.let { runCatching { it.stop() }; it.release() }
        track = null
        if (Build.VERSION.SDK_INT >= 34) mixerDevice?.let { am.clearPreferredMixerAttributes(attrs, it) }
        mixerDevice = null
    }

    companion object {
        fun isUsb(d: AudioDeviceInfo) =
            d.type == AudioDeviceInfo.TYPE_USB_DEVICE || d.type == AudioDeviceInfo.TYPE_USB_HEADSET

        /** Lista de mezcladores sin repetir, con un resumen de si alguno es bit-perfect. */
        @SuppressLint("NewApi")
        fun mixerSummary(list: List<AudioMixerAttributes>): String {
            if (list.isEmpty()) return "ninguno"
            val distinct = list.map { describe(it) }.distinct()
            val anyBp = list.any { it.mixerBehavior == AudioMixerAttributes.MIXER_BEHAVIOR_BIT_PERFECT }
            return (if (anyBp) "" else "[ninguno es bit-perfect] ") + distinct.joinToString(" | ")
        }

        fun deviceName(d: AudioDeviceInfo) = "${d.productName} · ${typeName(d.type)} (#${d.id})"

        fun typeName(t: Int) = when (t) {
            AudioDeviceInfo.TYPE_BUILTIN_SPEAKER -> "altavoz"
            AudioDeviceInfo.TYPE_BUILTIN_EARPIECE -> "auricular del teléfono"
            AudioDeviceInfo.TYPE_WIRED_HEADPHONES -> "audífonos con cable"
            AudioDeviceInfo.TYPE_WIRED_HEADSET -> "headset con cable"
            AudioDeviceInfo.TYPE_USB_DEVICE -> "USB"
            AudioDeviceInfo.TYPE_USB_HEADSET -> "headset USB"
            AudioDeviceInfo.TYPE_USB_ACCESSORY -> "accesorio USB"
            AudioDeviceInfo.TYPE_BLUETOOTH_A2DP -> "Bluetooth A2DP"
            AudioDeviceInfo.TYPE_BLUETOOTH_SCO -> "Bluetooth SCO"
            AudioDeviceInfo.TYPE_BLE_HEADSET -> "Bluetooth LE"
            AudioDeviceInfo.TYPE_HDMI -> "HDMI"
            AudioDeviceInfo.TYPE_TELEPHONY -> "telefonía"
            AudioDeviceInfo.TYPE_REMOTE_SUBMIX -> "submix remoto"
            else -> "tipo $t"
        }

        fun encodingBits(e: Int) = when (e) {
            AudioFormat.ENCODING_PCM_8BIT -> 8
            AudioFormat.ENCODING_PCM_16BIT -> 16
            AudioFormat.ENCODING_PCM_24BIT_PACKED, AudioFormat.ENCODING_PCM_FLOAT -> 24
            AudioFormat.ENCODING_PCM_32BIT -> 32
            else -> 0
        }

        /** Dirección que Android le da a un dispositivo USB de audio, p. ej. "card=1;device=0". */
        fun address(d: AudioDeviceInfo): String = d.address.ifEmpty { "sin dirección" }

        fun encodingName(e: Int) = when (e) {
            AudioFormat.ENCODING_PCM_16BIT -> "PCM 16"
            AudioFormat.ENCODING_PCM_24BIT_PACKED -> "PCM 24"
            AudioFormat.ENCODING_PCM_32BIT -> "PCM 32"
            AudioFormat.ENCODING_PCM_FLOAT -> "float"
            AudioFormat.ENCODING_PCM_8BIT -> "PCM 8"
            AudioFormat.ENCODING_DSD -> "DSD"
            else -> "codificación $e"
        }

        @SuppressLint("NewApi")
        fun describe(m: AudioMixerAttributes): String {
            val f = m.format
            val behavior = if (m.mixerBehavior == AudioMixerAttributes.MIXER_BEHAVIOR_BIT_PERFECT) "bit-perfect" else "normal"
            return "${f.sampleRate} Hz ${encodingName(f.encoding)} ${f.channelCount}ch $behavior"
        }
    }
}
