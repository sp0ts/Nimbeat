package app.nimbeat.engine

import android.annotation.SuppressLint
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioMixerAttributes
import android.os.Build

/**
 * Elección del mezclador de Android para un DAC USB (D-27, modo Compartido). Pide a Android que abra el
 * dispositivo a la frecuencia y resolución del archivo, con comportamiento bit-perfect si existe (D-21).
 * Requiere el permiso MODIFY_AUDIO_SETTINGS en la app.
 */
class AndroidMixer(private val am: AudioManager) {
    private var device: AudioDeviceInfo? = null

    enum class Result { BIT_PERFECT, NO_RESAMPLING, RESAMPLED, NOT_AVAILABLE }

    data class Outcome(val result: Result, val detail: String, val offered: String)

    @SuppressLint("NewApi")
    fun request(device: AudioDeviceInfo?, rate: Int, channels: Int, container: NativeEngine.Container, preferBitPerfect: Boolean): Outcome {
        clear()
        if (Build.VERSION.SDK_INT < 34) return Outcome(Result.NOT_AVAILABLE, "Requiere Android 14 (este equipo tiene ${Build.VERSION.SDK_INT})", "")
        if (device == null) return Outcome(Result.NOT_AVAILABLE, "Sin dispositivo de salida elegido", "")
        val supported = am.getSupportedMixerAttributes(device)
        val offered = summary(supported)
        val encoding = encodingOf(container)
        val same = supported.filter { it.format.sampleRate == rate && it.format.channelCount == channels }
        val bp = same.filter { it.mixerBehavior == AudioMixerAttributes.MIXER_BEHAVIOR_BIT_PERFECT }
        val normal = same.filter { it.mixerBehavior != AudioMixerAttributes.MIXER_BEHAVIOR_BIT_PERFECT }
        val bits = bitsOf(encoding)
        if (same.isEmpty()) return Outcome(Result.RESAMPLED, "Android no ofrece ${rate} Hz para este DAC: va a remuestrear", offered)
        // Preferencia: bit-perfect con la misma codificación, luego "normal" igual, luego la menor que no recorte
        // y, si no hay, la de más bits (sin remuestreo, pero reduciendo la resolución).
        val pick = (if (preferBitPerfect) bp.firstOrNull { it.format.encoding == encoding } else null)
            ?: normal.firstOrNull { it.format.encoding == encoding }
            ?: normal.filter { bitsOf(it.format.encoding) >= bits }.minByOrNull { bitsOf(it.format.encoding) }
            ?: normal.maxByOrNull { bitsOf(it.format.encoding) }
            ?: return Outcome(Result.RESAMPLED, "Android no ofrece un mezclador normal a ${rate} Hz para este DAC", offered)
        val ok = am.setPreferredMixerAttributes(ATTRIBUTES, device, pick)
        if (!ok) return Outcome(Result.RESAMPLED, "Android rechazó la solicitud de ${describe(pick)}", offered)
        this.device = device
        val isBp = pick.mixerBehavior == AudioMixerAttributes.MIXER_BEHAVIOR_BIT_PERFECT
        return Outcome(if (isBp) Result.BIT_PERFECT else Result.NO_RESAMPLING, describe(pick), offered)
    }

    /** Frecuencias que Android ofrece para el DAC (Android 14+). Vacío: no se sabe (versiones anteriores). */
    @SuppressLint("NewApi")
    fun rates(device: AudioDeviceInfo, channels: Int = 2): IntArray {
        if (Build.VERSION.SDK_INT < 34) return IntArray(0)
        return runCatching {
            am.getSupportedMixerAttributes(device).filter { it.format.channelCount == channels }
                .map { it.format.sampleRate }.distinct().sorted().toIntArray()
        }.getOrDefault(IntArray(0))
    }

    /** true si Android ofrece un mezclador bit-perfect con esa frecuencia y contenedor para el DAC. */
    @SuppressLint("NewApi")
    fun hasBitPerfect(device: AudioDeviceInfo, rate: Int, channels: Int, container: NativeEngine.Container): Boolean {
        if (Build.VERSION.SDK_INT < 34) return false
        val encoding = encodingOf(container)
        return am.getSupportedMixerAttributes(device).any {
            it.mixerBehavior == AudioMixerAttributes.MIXER_BEHAVIOR_BIT_PERFECT && it.format.sampleRate == rate &&
                it.format.channelCount == channels && it.format.encoding == encoding
        }
    }

    @SuppressLint("NewApi")
    fun clear() {
        val d = device ?: return
        if (Build.VERSION.SDK_INT >= 34) runCatching { am.clearPreferredMixerAttributes(ATTRIBUTES, d) }
        device = null
    }

    companion object {
        val ATTRIBUTES: AudioAttributes = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_MEDIA)
            .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
            .build()

        /**
         * Contenedor para Compartido (D-109): 16 bit tal cual; más de 16 bit en 32 bit (los 24 bit caben exactos).
         * El PCM 24 empaquetado solo si Android lo ofrece bit-perfect: en el S24 con el Q11, el mezclador normal a
         * 24 bit con 44,1 kHz suena cortado, y a 16 o 32 bit no.
         */
        fun sharedContainerFor(validBits: Int, bitPerfect24: Boolean): NativeEngine.Container = when {
            validBits <= 16 -> NativeEngine.Container.S16
            Build.VERSION.SDK_INT < 31 -> NativeEngine.Container.FLOAT
            validBits <= 24 && bitPerfect24 -> NativeEngine.Container.S24_PACKED
            else -> NativeEngine.Container.S32
        }

        /** Contenedor de la salida Android según los bits del cable (exacto hasta 24 bits en float). */
        fun containerFor(validBits: Int): NativeEngine.Container = when {
            validBits <= 16 -> NativeEngine.Container.S16
            Build.VERSION.SDK_INT < 31 -> NativeEngine.Container.FLOAT
            validBits <= 24 -> NativeEngine.Container.S24_PACKED
            else -> NativeEngine.Container.S32
        }

        fun encodingOf(c: NativeEngine.Container) = when (c) {
            NativeEngine.Container.S16 -> AudioFormat.ENCODING_PCM_16BIT
            NativeEngine.Container.S24_PACKED -> AudioFormat.ENCODING_PCM_24BIT_PACKED
            NativeEngine.Container.S32 -> AudioFormat.ENCODING_PCM_32BIT
            NativeEngine.Container.FLOAT -> AudioFormat.ENCODING_PCM_FLOAT
        }

        fun bitsOf(encoding: Int) = when (encoding) {
            AudioFormat.ENCODING_PCM_8BIT -> 8
            AudioFormat.ENCODING_PCM_16BIT -> 16
            AudioFormat.ENCODING_PCM_24BIT_PACKED, AudioFormat.ENCODING_PCM_FLOAT -> 24
            AudioFormat.ENCODING_PCM_32BIT -> 32
            else -> 0
        }

        fun encodingName(e: Int) = when (e) {
            AudioFormat.ENCODING_PCM_16BIT -> "PCM 16"
            AudioFormat.ENCODING_PCM_24BIT_PACKED -> "PCM 24"
            AudioFormat.ENCODING_PCM_32BIT -> "PCM 32"
            AudioFormat.ENCODING_PCM_FLOAT -> "float"
            else -> "codificación $e"
        }

        fun isUsb(d: AudioDeviceInfo) = d.type == AudioDeviceInfo.TYPE_USB_DEVICE || d.type == AudioDeviceInfo.TYPE_USB_HEADSET

        @SuppressLint("NewApi")
        fun describe(m: AudioMixerAttributes): String {
            val bp = if (m.mixerBehavior == AudioMixerAttributes.MIXER_BEHAVIOR_BIT_PERFECT) "bit-perfect" else "normal"
            return "${m.format.sampleRate} Hz ${encodingName(m.format.encoding)} ${m.format.channelCount} ch $bp"
        }

        @SuppressLint("NewApi")
        fun summary(list: List<AudioMixerAttributes>): String {
            if (list.isEmpty()) return "ninguno"
            val anyBp = list.any { it.mixerBehavior == AudioMixerAttributes.MIXER_BEHAVIOR_BIT_PERFECT }
            return (if (anyBp) "" else "[ninguno es bit-perfect] ") + list.map { describe(it) }.distinct().joinToString(" | ")
        }
    }
}
