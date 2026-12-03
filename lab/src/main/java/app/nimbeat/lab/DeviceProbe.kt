package app.nimbeat.lab

import android.annotation.SuppressLint
import android.content.Context
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.os.Build

/**
 * Informe de lo que Android expone sobre las salidas de audio. Sirve para el LG G7/V50 (Quad DAC):
 * muestra qué frecuencias y formatos anuncia la salida de audífonos y si un AudioTrack de alta resolución
 * queda abierto a esa frecuencia o el sistema lo remuestrea.
 */
object DeviceProbe {
    @SuppressLint("NewApi")
    fun run(context: Context): String = buildString {
        val am = context.getSystemService(AudioManager::class.java)
        appendLine("Equipo: ${Build.MANUFACTURER} ${Build.MODEL} (${Build.DEVICE}) · Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})")
        appendLine("Frecuencia nativa del mezclador: ${am.getProperty(AudioManager.PROPERTY_OUTPUT_SAMPLE_RATE)} Hz · frames por búfer: ${am.getProperty(AudioManager.PROPERTY_OUTPUT_FRAMES_PER_BUFFER)}")
        appendLine("Hi-Res (FEATURE_AUDIO_PRO): ${context.packageManager.hasSystemFeature("android.hardware.audio.pro")}")
        appendLine()
        for (d in am.getDevices(AudioManager.GET_DEVICES_OUTPUTS)) {
            appendLine("■ ${AndroidOutput.deviceName(d)}")
            if (AndroidOutput.isUsb(d)) appendLine("   dirección: ${AndroidOutput.address(d)}")
            appendLine("   frecuencias: ${d.sampleRates.takeIf { it.isNotEmpty() }?.joinToString() ?: "cualquiera"}")
            appendLine("   formatos: ${d.encodings.takeIf { it.isNotEmpty() }?.joinToString { AndroidOutput.encodingName(it) } ?: "cualquiera"}")
            appendLine("   canales: ${d.channelCounts.takeIf { it.isNotEmpty() }?.joinToString() ?: "cualquiera"}")
            if (Build.VERSION.SDK_INT >= 34) {
                val mixers = runCatching { am.getSupportedMixerAttributes(d) }.getOrDefault(emptyList())
                if (mixers.isNotEmpty()) appendLine("   mezcladores: ${AndroidOutput.mixerSummary(mixers)}")
            }
            if (d.type == AudioDeviceInfo.TYPE_WIRED_HEADPHONES || d.type == AudioDeviceInfo.TYPE_WIRED_HEADSET ||
                d.type == AudioDeviceInfo.TYPE_USB_DEVICE || d.type == AudioDeviceInfo.TYPE_USB_HEADSET
            ) {
                for (rate in intArrayOf(44100, 96000, 192000)) appendLine("   prueba ${rate / 1000.0} kHz: ${probeTrack(d, rate)}")
            }
        }
    }

    private fun probeTrack(device: AudioDeviceInfo, rate: Int): String {
        val encoding = if (Build.VERSION.SDK_INT >= 31) AudioFormat.ENCODING_PCM_24BIT_PACKED else AudioFormat.ENCODING_PCM_FLOAT
        val format = AudioFormat.Builder().setSampleRate(rate).setEncoding(encoding)
            .setChannelMask(AudioFormat.CHANNEL_OUT_STEREO).build()
        val min = AudioTrack.getMinBufferSize(rate, AudioFormat.CHANNEL_OUT_STEREO, encoding)
        if (min <= 0) return "formato rechazado"
        return try {
            val t = AudioTrack.Builder()
                .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).build())
                .setAudioFormat(format).setBufferSizeInBytes(min * 2).build()
            t.preferredDevice = device
            t.play()
            Thread.sleep(150)
            val routed = t.routedDevice
            // La latencia (método oculto) delata si hay un remuestreo o mezcla intermedia; se intenta leer por reflexión.
            val latency = runCatching { AudioTrack::class.java.getMethod("getLatency").invoke(t) as Int }.getOrNull()
            val out = "abierto a ${t.sampleRate} Hz ${AndroidOutput.encodingName(t.audioFormat)}, ruta: " +
                (routed?.let { AndroidOutput.deviceName(it) } ?: "?") + (latency?.let { ", latencia $it ms" } ?: "")
            t.stop(); t.release()
            out
        } catch (e: Exception) {
            "error: ${e.message}"
        }
    }
}
