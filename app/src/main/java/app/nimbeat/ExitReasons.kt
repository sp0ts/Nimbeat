package app.nimbeat

import android.app.ActivityManager
import android.app.ApplicationExitInfo
import android.content.Context
import android.os.Build
import androidx.annotation.RequiresApi
import app.nimbeat.player.OpenTrouble
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Por qué Android cerró Nimbeat las últimas veces (D-344, Android 11 o más), con lo que hacía en ese momento. Sin datos personales. */
object ExitReasons {
    /** Lo que Android guardará si cierra la app ahora ("sonando", "en pausa"…). */
    fun remember(context: Context, state: String) {
        if (Build.VERSION.SDK_INT >= 30) runCatching { context.getSystemService(ActivityManager::class.java).setProcessStateSummary(state.toByteArray()) }
    }

    /** Las últimas, la más nueva primero; vacía si Android no lo dice. */
    fun last(context: Context, most: Int = 3): List<String> {
        if (Build.VERSION.SDK_INT < 30) return emptyList()
        return runCatching { context.getSystemService(ActivityManager::class.java).getHistoricalProcessExitReasons(context.packageName, 0, most).map(::line) }
            .getOrDefault(emptyList())
    }

    @RequiresApi(30)
    private fun line(e: ApplicationExitInfo): String {
        val at = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.ROOT).format(Date(e.timestamp))
        val state = e.processStateSummary?.let { String(it) }?.takeIf { it.isNotBlank() } ?: "no se sabe qué hacía"
        return "[$at] ${reason(e.reason)} · $state · importancia ${e.importance}, estado ${e.status}" +
            (e.description?.takeIf { it.isNotBlank() }?.let { " · ${OpenTrouble.clean(it)}" } ?: "")
    }

    private fun reason(code: Int): String = when (code) {
        ApplicationExitInfo.REASON_EXIT_SELF -> "se cerró sola"
        ApplicationExitInfo.REASON_SIGNALED -> "Android la terminó con una señal"
        ApplicationExitInfo.REASON_LOW_MEMORY -> "faltaba memoria"
        ApplicationExitInfo.REASON_CRASH -> "un error de la app"
        ApplicationExitInfo.REASON_CRASH_NATIVE -> "un error del motor (nativo)"
        ApplicationExitInfo.REASON_ANR -> "dejó de responder"
        ApplicationExitInfo.REASON_INITIALIZATION_FAILURE -> "no alcanzó a abrir"
        ApplicationExitInfo.REASON_PERMISSION_CHANGE -> "cambió un permiso"
        ApplicationExitInfo.REASON_EXCESSIVE_RESOURCE_USAGE -> "Android dice que gastaba demasiado"
        ApplicationExitInfo.REASON_USER_REQUESTED -> "la cerró la persona (o se actualizó)"
        ApplicationExitInfo.REASON_USER_STOPPED -> "se detuvo el usuario del teléfono"
        ApplicationExitInfo.REASON_DEPENDENCY_DIED -> "se cerró algo de lo que dependía"
        ApplicationExitInfo.REASON_OTHER -> "la cerró el sistema"
        14 -> "Android la tenía congelada"
        15 -> "se desactivó la app"
        16 -> "se actualizó la app"
        else -> "motivo $code"
    }
}
