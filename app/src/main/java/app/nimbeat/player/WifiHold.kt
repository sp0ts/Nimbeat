package app.nimbeat.player

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.net.wifi.WifiManager
import android.os.Handler
import android.os.Looper

/**
 * El Wi-Fi despierto mientras la música llega o sale por él (D-344): un equipo de la red, o canciones de la nube o de un servidor que
 * suenan en el teléfono. Desde Android 14 el sistema solo lo respeta con la app delante y la pantalla encendida. Sin una red Wi-Fi no se retiene nada; si vuelve, se retoma. Todo se llama desde el hilo principal.
 */
internal class WifiHold(private val context: Context) {
    @Suppress("DEPRECATION")
    private val lock = context.applicationContext.getSystemService(WifiManager::class.java)
        ?.createWifiLock(WifiManager.WIFI_MODE_FULL_HIGH_PERF, "Nimbeat:red")?.apply { setReferenceCounted(false) }
    private val networks = HashSet<Network>()
    private var watch: ConnectivityManager.NetworkCallback? = null

    val held: Boolean get() = lock?.isHeld == true

    fun want(on: Boolean) {
        val cm = context.getSystemService(ConnectivityManager::class.java) ?: return
        val old = watch
        if (on == (old != null)) return
        if (old != null) {
            watch = null
            networks.clear()
            runCatching { cm.unregisterNetworkCallback(old) }
            return update()
        }
        val cb = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) { if (watch === this) { networks += network; update() } }
            override fun onLost(network: Network) { if (watch === this) { networks -= network; update() } }
        }
        watch = cb
        val wifi = NetworkRequest.Builder().addTransportType(NetworkCapabilities.TRANSPORT_WIFI).build()   // también una sin internet: el servidor puede estar en casa
        runCatching { cm.registerNetworkCallback(wifi, cb, Handler(Looper.getMainLooper())) }
    }

    private fun update() {
        val l = lock ?: return
        if (networks.isNotEmpty() == l.isHeld) return
        runCatching { if (l.isHeld) l.release() else l.acquire() }
    }
}
