package app.nimbeat.library.net

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities

/**
 * La red actual cobra por uso (datos móviles, o un Wi-Fi marcado como "de uso medido"). Sin red se toma como
 * no medida: no hay nada que ahorrar y así no se ocultan copias que igual van a fallar por otro motivo.
 */
fun isMetered(context: Context): Boolean {
    val cm = context.getSystemService(ConnectivityManager::class.java) ?: return false
    val caps = cm.activeNetwork?.let(cm::getNetworkCapabilities) ?: return false
    return !caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED)
}

/** Hay alguna red con internet. */
fun isOnline(context: Context): Boolean {
    val cm = context.getSystemService(ConnectivityManager::class.java) ?: return true
    val caps = cm.activeNetwork?.let(cm::getNetworkCapabilities) ?: return false
    return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
}
