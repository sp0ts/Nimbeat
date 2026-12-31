package app.nimbeat.engine

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.usb.UsbConstants
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbDeviceConnection
import android.hardware.usb.UsbManager
import android.os.Build
import androidx.core.content.ContextCompat
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume

/**
 * Encuentra el DAC USB, pide permiso y abre la conexión reclamando sus interfaces de audio.
 * Al reclamarlas con force=true, Android suelta el DAC: desde ese momento solo Nimbeat lo usa (modo exclusivo).
 */
class UsbDac(private val context: Context) {
    private val manager = context.getSystemService(UsbManager::class.java)
    private var connection: UsbDeviceConnection? = null
    var device: UsbDevice? = null
        private set
    /** Interfaces de audio del DAC abierto que Android no dejó tomar (micrófono, control). Sin la de control puede no haber volumen ni frecuencia. */
    var unclaimed: List<Int> = emptyList()
        private set

    fun findAudioDevices(): List<UsbDevice> = manager.deviceList.values.filter { dev ->
        (0 until dev.interfaceCount).any {
            val i = dev.getInterface(it)
            i.interfaceClass == UsbConstants.USB_CLASS_AUDIO && i.interfaceSubclass == STREAMING
        }
    }

    fun describe(dev: UsbDevice): String =
        "${dev.manufacturerName ?: "?"} ${dev.productName ?: "?"} (%04x:%04x)".format(dev.vendorId, dev.productId)

    /** Ya hay permiso para usarlo: abrirlo no le pregunta nada a la persona. */
    fun allowed(dev: UsbDevice): Boolean = manager.hasPermission(dev)

    suspend fun requestPermission(dev: UsbDevice): Boolean {
        if (allowed(dev)) return true
        return suspendCancellableCoroutine { cont ->
            val action = "${context.packageName}.USB_PERMISSION"
            val receiver = object : BroadcastReceiver() {
                override fun onReceive(c: Context, intent: Intent) {
                    runCatching { context.unregisterReceiver(this) }
                    if (cont.isActive) cont.resume(intent.getBooleanExtra(UsbManager.EXTRA_PERMISSION_GRANTED, false))
                }
            }
            ContextCompat.registerReceiver(context, receiver, IntentFilter(action), ContextCompat.RECEIVER_NOT_EXPORTED)
            cont.invokeOnCancellation { runCatching { context.unregisterReceiver(receiver) } }
            val flags = if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0
            val intent = Intent(action).setPackage(context.packageName)
            manager.requestPermission(dev, PendingIntent.getBroadcast(context, 0, intent, flags))
        }
    }

    /**
     * Devuelve (fd, descriptores), o null si Android no lo abre o no suelta la interfaz por la que sale la música (D-298): sin ella
     * no hay nada que hacer, y lo que se alcanzó a tomar se devuelve. Las demás se toman si se puede y no impiden sonar ([unclaimed]).
     */
    fun open(dev: UsbDevice): Pair<Int, ByteArray>? {
        close()
        val conn = manager.openDevice(dev) ?: return null
        connection = conn
        device = dev
        val audio = (0 until dev.interfaceCount).map { dev.getInterface(it) }.filter { it.interfaceClass == UsbConstants.USB_CLASS_AUDIO }
        // Solo AudioStreaming: una interfaz MIDI también tiene un endpoint de salida.
        val playback = audio.filter { i -> i.interfaceSubclass == STREAMING && (0 until i.endpointCount).any { i.getEndpoint(it).direction == UsbConstants.USB_DIR_OUT } }.map { it.id }.toSet()
        val (claimed, missed) = audio.filter { it.alternateSetting == 0 }.partition { conn.claimInterface(it, true) }
        if (playback.isNotEmpty() && claimed.none { it.id in playback }) {
            close()
            return null
        }
        unclaimed = missed.map { it.id }
        return conn.fileDescriptor to conn.rawDescriptors
    }

    /**
     * Devuelve el DAC a Android sin desconectar el cable: suelta las interfaces de audio y pide al kernel que
     * vuelva a conectar su driver. [reconnect] recibe (fd, interfaces) y hace el ioctl USBDEVFS_CONNECT.
     * Antes de llamarla hay que detener la salida USB del motor.
     */
    fun releaseToSystem(reconnect: (Int, IntArray) -> String): String {
        val c = connection ?: return "No había un DAC tomado por Nimbeat."
        val d = device ?: return "No había un DAC tomado por Nimbeat."
        val audio = (0 until d.interfaceCount).map { d.getInterface(it) }
            .filter { it.interfaceClass == UsbConstants.USB_CLASS_AUDIO && it.alternateSetting == 0 }
        val sb = StringBuilder()
        for (intf in audio) {
            val ok = runCatching { c.releaseInterface(intf) }.getOrDefault(false)
            sb.append("interfaz ${intf.id}: ${if (ok) "liberada" else "no se pudo liberar"}\n")
        }
        sb.append(reconnect(c.fileDescriptor, audio.map { it.id }.toIntArray()))
        c.close()
        connection = null
        device = null
        return sb.toString().trimEnd()
    }

    fun close() {
        connection?.let { c ->
            device?.let { d ->
                for (i in 0 until d.interfaceCount) runCatching { c.releaseInterface(d.getInterface(i)) }
            }
            c.close()
        }
        connection = null
        device = null
        unclaimed = emptyList()
    }

    private companion object {
        const val STREAMING = 2   // bInterfaceSubClass de AudioStreaming
    }
}
