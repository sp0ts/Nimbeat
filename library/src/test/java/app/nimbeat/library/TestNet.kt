package app.nimbeat.library

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import androidx.test.core.app.ApplicationProvider
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.ShadowNetworkCapabilities

/**
 * La red de Robolectric viene sin "no medida", o sea, como datos móviles. Las pruebas que no son de ahorro de datos
 * la dejan como Wi-Fi (D-146: las carpetas de la casa son "Solo con Wi-Fi").
 */
fun testNetwork(metered: Boolean) {
    val cm = ApplicationProvider.getApplicationContext<Context>().getSystemService(ConnectivityManager::class.java)
    val caps = ShadowNetworkCapabilities.newInstance()
    shadowOf(caps).addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    if (!metered) shadowOf(caps).addCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED)
    shadowOf(cm).setNetworkCapabilities(cm.activeNetwork, caps)
}
