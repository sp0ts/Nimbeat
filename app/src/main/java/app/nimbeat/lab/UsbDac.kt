package app.nimbeat.lab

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

    fun findAudioDevices(): List<UsbDevice> = manager.deviceList.values.filter { dev ->
        (0 until dev.interfaceCount).any {
            val i = dev.getInterface(it)
            i.interfaceClass == UsbConstants.USB_CLASS_AUDIO && i.interfaceSubclass == 2
        }
    }

    fun describe(dev: UsbDevice): String =
        "${dev.manufacturerName ?: "?"} ${dev.productName ?: "?"} (%04x:%04x)".format(dev.vendorId, dev.productId)

    suspend fun requestPermission(dev: UsbDevice): Boolean {
        if (manager.hasPermission(dev)) return true
        return suspendCancellableCoroutine { cont ->
            val action = "${context.packageName}.USB_PERMISSION"
            val receiver = object : BroadcastReceiver() {
                override fun onReceive(c: Context, intent: Intent) {
                    context.unregisterReceiver(this)
                    if (cont.isActive) cont.resume(intent.getBooleanExtra(UsbManager.EXTRA_PERMISSION_GRANTED, false))
                }
            }
            ContextCompat.registerReceiver(context, receiver, IntentFilter(action), ContextCompat.RECEIVER_NOT_EXPORTED)
            val flags = if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0
            val intent = Intent(action).setPackage(context.packageName)
            manager.requestPermission(dev, PendingIntent.getBroadcast(context, 0, intent, flags))
        }
    }

    /** Devuelve (fd, descriptores) o null. */
    fun open(dev: UsbDevice): Pair<Int, ByteArray>? {
        close()
        val conn = manager.openDevice(dev) ?: return null
        for (i in 0 until dev.interfaceCount) {
            val intf = dev.getInterface(i)
            if (intf.interfaceClass == UsbConstants.USB_CLASS_AUDIO && intf.alternateSetting == 0) {
                conn.claimInterface(intf, true)
            }
        }
        connection = conn
        device = dev
        return conn.fileDescriptor to conn.rawDescriptors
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
    }
}
