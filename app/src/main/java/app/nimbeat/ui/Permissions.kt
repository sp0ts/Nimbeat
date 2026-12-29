package app.nimbeat.ui

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect

// Los permisos de Android que usa Nimbeat (D-345).

/** Lo que se sabe de los permisos sin preguntarle a la persona. */
internal object Permissions {
    private fun prefs(c: Context) = c.getSharedPreferences("ui", Context.MODE_PRIVATE)

    fun granted(c: Context, permission: String) = c.checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED

    /** Ya se preguntó y no se dio. */
    fun refused(c: Context, permission: String) = !granted(c, permission) && prefs(c).getBoolean("asked:$permission", false)

    /** Se preguntó y Android ya no muestra la pregunta: solo queda el ajuste del sistema. */
    fun blocked(c: Context, permission: String) = refused(c, permission) && c.activity()?.shouldShowRequestPermissionRationale(permission) == false

    fun noteAsked(c: Context, permission: String) = prefs(c).edit().putBoolean("asked:$permission", true).apply()

    /** Abre una pantalla de ajustes del sistema; si este teléfono no la tiene, la ficha de la app. */
    fun open(c: Context, intent: Intent = details(c)) {
        try { c.startActivity(intent) } catch (_: ActivityNotFoundException) { runCatching { c.startActivity(details(c)) } }
    }

    fun details(c: Context) = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", c.packageName, null))
}

private tailrec fun Context.activity(): Activity? = this as? Activity ?: (this as? ContextWrapper)?.baseContext?.activity()

/** Un permiso en pantalla: cómo está y cómo pedirlo. */
internal class Ask(val granted: Boolean, val refused: Boolean, val blocked: Boolean, val request: () -> Unit)

/** Cuántas veces se volvió a mirar: cambia al volver a la app, porque un permiso se puede dar o quitar en los ajustes. */
@Composable
internal fun rememberReturns(): Int {
    var n by remember { mutableIntStateOf(0) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { n++ }
    return n
}

/** El permiso [permission]; [onAnswer] avisa al contestar. Si Android ya no muestra la pregunta, [Ask.request] abre los ajustes de la app. */
@Composable
internal fun rememberAsk(permission: String, onAnswer: () -> Unit = {}): Ask {
    val context = LocalContext.current
    var answers by remember { mutableIntStateOf(0) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        Permissions.noteAsked(context, permission)
        answers++
        onAnswer()
    }
    val returns = rememberReturns()
    return remember(permission, answers, returns) {
        val blocked = Permissions.blocked(context, permission)
        Ask(Permissions.granted(context, permission), Permissions.refused(context, permission), blocked) {
            if (blocked) Permissions.open(context) else launcher.launch(permission)
        }
    }
}
