package app.nimbeat.remote

import app.nimbeat.R
import app.nimbeat.ui.str

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.wifi.WifiManager
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import java.net.Inet4Address
import java.net.InetAddress
import java.util.concurrent.TimeUnit

/**
 * Los equipos de la red (fase 4, D-124): Chromecast (MediaRouter) y DLNA (SSDP). La búsqueda activa corre mientras el
 * selector de salida o Ajustes › Salidas están abiertos; los equipos encontrados se recuerdan hasta cerrar la app.
 */
class RemoteDevices(private val context: Context) {
    val devices = mutableStateListOf<RemoteDevice>()
    @androidx.annotation.VisibleForTesting
    internal var keepDevicesForTest = false
    /** En pruebas, un equipo de mentira. */
    @androidx.annotation.VisibleForTesting
    internal var connectForTest: (suspend (RemoteDevice) -> Renderer)? = null
    var searching by mutableStateOf(false); private set
    var note by mutableStateOf<String?>(null); private set

    /** Para las capturas de la hoja de Sonido: el estado de la búsqueda, sin buscar. */
    @androidx.annotation.VisibleForTesting
    internal fun showSearchForTest(active: Boolean, problem: String? = null) { searching = active; note = problem }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val cast by lazy { CastLink(context) }
    private val dlna = HashMap<String, String>()   // id → LOCATION
    private var search: Job? = null
    private var watchers = 0
    val http: OkHttpClient by lazy {
        OkHttpClient.Builder().connectTimeout(4, TimeUnit.SECONDS).readTimeout(8, TimeUnit.SECONDS).build()
    }

    /** La pantalla que muestra equipos se abrió: busca. Cada [watch] lleva su [unwatch]. */
    fun watch() {
        watchers++
        if (watchers == 1 && !keepDevicesForTest) refresh()
    }

    fun unwatch() {
        watchers = (watchers - 1).coerceAtLeast(0)
        if (watchers == 0) runCatching { cast.stopDiscovery() }
    }

    fun refresh() {
        if (search?.isActive == true) return
        search = scope.launch {
            searching = true
            note = null
            try {
                if (cast.init()) cast.startDiscovery(active = true) { syncCast() } else note = cast.unavailable
                syncCast()
                val local = localAddress(context)
                if (local == null) {
                    note = str(R.string.rm_connect_wifi)
                } else withMulticast {
                    Ssdp.search(local) { location, _ -> scope.launch { addDlna(location) } }
                }
                delay(1500)   // los Chromecast pueden tardar un poco más que DLNA en aparecer
                syncCast()
            } catch (e: Exception) {
                note = str(R.string.rm_search_failed, e.message.orEmpty())
            } finally {
                searching = false
            }
        }
    }

    private suspend fun addDlna(location: String) {
        val d = DlnaRenderer.describe(http, location) ?: return
        if (d.avTransport == null) return
        val dev = DlnaRenderer.deviceOf(d)
        dlna[dev.id] = location
        devices.removeAll { it.id == dev.id }
        devices += dev
    }

    private fun syncCast() {
        val now = runCatching { cast.devices() }.getOrDefault(emptyList())
        if (!keepDevicesForTest) devices.removeAll { it.kind == RemoteDevice.Kind.CAST && now.none { n -> n.id == it.id } }
        now.forEach { n -> if (devices.none { it.id == n.id }) devices += n }
    }

    suspend fun connect(dev: RemoteDevice): Renderer = connectForTest?.invoke(dev) ?: when (dev.kind) {
        RemoteDevice.Kind.CAST -> {
            if (!cast.init()) throw RemoteException(cast.unavailable ?: str(R.string.rm_cast_unavailable))
            cast.connect(dev)
        }
        RemoteDevice.Kind.DLNA -> DlnaRenderer.connect(http, dlna[dev.id] ?: throw RemoteException(str(R.string.rm_gone)))
    }

    private inline fun <T> withMulticast(block: () -> T): T {
        val wifi = context.applicationContext.getSystemService(WifiManager::class.java)
        val lock = runCatching { wifi?.createMulticastLock("Nimbeat:ssdp")?.apply { setReferenceCounted(false); acquire() } }.getOrNull()
        try { return block() } finally { runCatching { lock?.release() } }
    }

    companion object {
        /** La dirección IPv4 del teléfono en la Wi-Fi (o Ethernet): la que usan los equipos para pedirle el audio. */
        fun localAddress(context: Context): InetAddress? {
            val cm = context.getSystemService(ConnectivityManager::class.java) ?: return null
            val nets = cm.allNetworks.filter { n ->
                val c = cm.getNetworkCapabilities(n) ?: return@filter false
                c.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) || c.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)
            }
            for (n in nets) {
                val lp = cm.getLinkProperties(n) ?: continue
                lp.linkAddresses.map { it.address }.firstOrNull { it is Inet4Address && !it.isLoopbackAddress }?.let { return it }
            }
            return null
        }
    }
}
