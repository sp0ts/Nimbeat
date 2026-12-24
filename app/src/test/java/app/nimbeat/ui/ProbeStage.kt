package app.nimbeat.ui

import android.content.Context
import android.content.ContextWrapper
import androidx.compose.runtime.MutableState
import app.nimbeat.NimbeatApp
import app.nimbeat.player.DirectProbeRunner
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

/**
 * La prueba de salida directa en una prueba, sin motor nativo ni sonido: el teléfono, los resultados y lo que suena se
 * escriben a mano. [context] envuelve al de la pantalla para que Ajustes use esta misma prueba, como en la app.
 */
internal class ProbeStage(base: Context, unfinished: String? = null) {
    init {
        base.applicationContext.getSharedPreferences("direct_probe", Context.MODE_PRIVATE).edit().putString("pending", unfinished).commit()
    }
    // La aplicación sin arrancar (onCreate no corre): solo presta la prueba.
    private val app = NimbeatApp().also {
        ContextWrapper::class.java.getDeclaredMethod("attachBaseContext", Context::class.java).apply { isAccessible = true }.invoke(it, base.applicationContext)
    }
    val probe: DirectProbeRunner = app.directProbe
    val context: Context = object : ContextWrapper(base) { override fun getApplicationContext(): Context = app }

    init {
        // Lo que llega al motor nativo falla aquí («UnsatisfiedLinkError»): que no tumbe la prueba.
        field("scope").set(probe, CoroutineScope(SupervisorJob() + Dispatchers.Main + CoroutineExceptionHandler { _, _ -> }))
    }

    private fun field(name: String) = DirectProbeRunner::class.java.getDeclaredField(name).apply { isAccessible = true }
    @Suppress("UNCHECKED_CAST")
    private fun <T> set(name: String, value: T) { (field("$name\$delegate").get(probe) as MutableState<T>).value = value }

    /** Un teléfono con las funciones del sistema, como lo describe la prueba (inventado). */
    fun phone(vararg info: String = PHONE) { set("info", info.toList()); set("ready", true) }
    fun plays(key: String?, live: String? = null) { set("playing", key); set("live", live) }
    fun verdict(key: String, text: String, tone: DirectProbeRunner.Tone) { probe.verdicts[key] = DirectProbeRunner.Verdict(text, tone) }

    companion object {
        val PHONE = arrayOf("Equipo: LGE LM-G710 (example) · Android 9 (API 28)", "Quad DAC declarado: true", "Ajuste Hi-Fi (hifi_mode): 1",
            "Salida ahora: audífonos con cable", "Funciones del sistema: encontradas\n  AudioTrack::set 9 (example)")
    }
}
