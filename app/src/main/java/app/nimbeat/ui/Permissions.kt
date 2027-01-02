package app.nimbeat.ui

import android.app.Activity
import android.app.ActivityManager
import android.app.NotificationManager
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.DocumentsContract
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import app.nimbeat.R
import app.nimbeat.library.Library
import app.nimbeat.library.db.SourceKind
import app.nimbeat.library.db.SourceRow
import app.nimbeat.player.Player
import app.nimbeat.ui.components.GlassGroup
import app.nimbeat.ui.components.GroupDivider
import app.nimbeat.ui.components.PrimaryButton
import app.nimbeat.ui.components.RowIcon
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

// Los permisos de Android que usa Nimbeat (D-345).

/** Lo que se sabe de los permisos sin preguntarle a la persona. */
internal object Permissions {
    private fun prefs(c: Context) = c.getSharedPreferences("ui", Context.MODE_PRIVATE)
    /** El de las notificaciones ya se guardaba con otro nombre, desde que se pide al descargar (D-141). */
    private fun asked(permission: String) = if (permission == NOTIFICATIONS) "askedNotifications" else "asked:$permission"

    fun granted(c: Context, permission: String) = c.checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED

    /** Ya se preguntó y no se dio. */
    fun refused(c: Context, permission: String) = !granted(c, permission) &&
        (prefs(c).getBoolean(asked(permission), false) || c.activity()?.shouldShowRequestPermissionRationale(permission) == true)

    /** Lo que queda es el ajuste del sistema: se preguntó más de una vez y lo más probable es que Android ya no lo haga. */
    fun blocked(c: Context, permission: String) = refused(c, permission) && !explains(c, permission) && prefs(c).getBoolean("settings:$permission", false)

    private fun explains(c: Context, permission: String) = c.activity()?.shouldShowRequestPermissionRationale(permission) == true

    fun noteAsked(c: Context, permission: String) = prefs(c).edit().putBoolean(asked(permission), true).apply()

    /**
     * Android contestó. Cerrar la pregunta con «Atrás» y un «no» definitivo llegan igual (sin permiso y sin [explains]). Antes de
     * un «no» definitivo siempre hubo otro, así que la primera vez es que se cerró y se puede preguntar de nuevo. Desde la segunda
     * no se puede saber, y se lleva a los ajustes, que sirven en los dos casos.
     */
    fun noteAnswer(c: Context, permission: String) {
        if (!granted(c, permission) && !explains(c, permission) && prefs(c).getBoolean(asked(permission), false))
            prefs(c).edit().putBoolean("settings:$permission", true).apply()
        noteAsked(c, permission)
    }

    /** Abre una pantalla de ajustes del sistema; si este teléfono no la tiene, la ficha de la app. */
    fun open(c: Context, intent: Intent = details(c)) {
        try { c.startActivity(intent) } catch (_: ActivityNotFoundException) { runCatching { c.startActivity(details(c)) } }
    }

    fun details(c: Context) = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", c.packageName, null))

    // Literales y no Manifest.permission: en los Android donde no existen, no se nombran ni se piden.
    const val NOTIFICATIONS = "android.permission.POST_NOTIFICATIONS"
    const val NEARBY = "android.permission.BLUETOOTH_CONNECT"

    fun asksNotifications() = Build.VERSION.SDK_INT >= 33
    fun hasNearby(c: Context) = Build.VERSION.SDK_INT >= 31 && c.packageManager.hasSystemFeature(PackageManager.FEATURE_BLUETOOTH)

    /** Se ven: con el permiso (Android 13 o más) y sin apagarlas en los ajustes. */
    fun notificationsOn(c: Context) = (!asksNotifications() || granted(c, NOTIFICATIONS)) &&
        c.getSystemService(NotificationManager::class.java)?.areNotificationsEnabled() != false

    fun battery(c: Context): Battery = when {
        c.getSystemService(ActivityManager::class.java)?.isBackgroundRestricted == true -> Battery.RESTRICTED
        c.getSystemService(PowerManager::class.java)?.isIgnoringBatteryOptimizations(c.packageName) == true -> Battery.FREE
        else -> Battery.NORMAL
    }

    /** Si la carpeta elegida [root] se puede leer: el permiso que dio Android sigue, y la carpeta responde. */
    suspend fun folder(c: Context, root: String): Folder = withContext(Dispatchers.IO) {
        val tree = Uri.parse(root)
        if (c.contentResolver.persistedUriPermissions.none { it.isReadPermission && it.uri == tree }) return@withContext Folder.DENIED
        try {
            val doc = DocumentsContract.buildDocumentUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree))
            val there = c.contentResolver.query(doc, arrayOf(DocumentsContract.Document.COLUMN_DOCUMENT_ID), null, null, null)?.use { it.moveToFirst() }
            if (there == true) Folder.OK else Folder.MISSING
        } catch (_: SecurityException) {
            Folder.DENIED
        } catch (_: Exception) {
            Folder.MISSING
        }
    }

    /**
     * Si vale la pena mostrar los permisos al abrir la app (D-345). Lo que ya se preguntó no cuenta: un «no» no se vuelve a
     * preguntar. «Optimizada» es lo normal en la batería, y tampoco cuenta.
     */
    suspend fun missing(c: Context, folders: List<String>): Boolean =
        asksNotifications() && !granted(c, NOTIFICATIONS) && !refused(c, NOTIFICATIONS) ||
            hasNearby(c) && !granted(c, NEARBY) && !refused(c, NEARBY) ||
            battery(c) == Battery.RESTRICTED || folders.any { folder(c, it) != Folder.OK }

    /** Se mostraron los permisos: no se abren solos otra vez, y al descargar ya no se piden las notificaciones. */
    fun noteShown(c: Context) = prefs(c).edit().putBoolean("permissionsShown", true).apply()
    fun shown(c: Context) = prefs(c).getBoolean("permissionsShown", false)
}

internal enum class Battery { FREE, NORMAL, RESTRICTED }
internal enum class Folder { OK, DENIED, MISSING }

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

/** El permiso [permission]; [onAnswer] avisa al contestar. Con [Ask.blocked], [Ask.request] abre los ajustes de la app. */
@Composable
internal fun rememberAsk(permission: String, onAnswer: () -> Unit = {}): Ask {
    val context = LocalContext.current
    var answers by remember { mutableIntStateOf(0) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        Permissions.noteAnswer(context, permission)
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

/** Una línea de la lista: qué es, cómo está y, si hay algo que hacer, el enlace que lo hace. [good] null: solo informa. */
@Composable
private fun PermissionRow(icon: ImageVector, title: String, detail: String, first: Boolean = false, good: Boolean? = null, bad: Boolean = false,
                          action: String? = null, onClick: () -> Unit = {}) {
    val large = LocalDensity.current.fontScale >= 1.4f   // con letra grande, el enlace va debajo: al lado dejaría una columna angosta
    if (!first) GroupDivider()
    Row(Modifier.fillMaxWidth().heightIn(min = if (first) 64.dp else 63.dp)
        .then(if (action != null) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier.semantics(mergeDescendants = true) { })
        .padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        RowIcon(icon, iconSize = 18.dp)
        Column(Modifier.weight(1f)) {
            Text(title, style = NbType.optionTitle, color = Nb.ink)
            Text(detail, style = NbType.secondary.tabular(), color = if (bad) Nb.warn else Nb.muted)
            if (action != null && large) Text(action, style = NbType.chip, color = Nb.ink, modifier = Modifier.padding(top = 4.dp))
        }
        if (action != null) { if (!large) Text(action, style = NbType.chip, color = Nb.ink, maxLines = 1) }
        else if (good == true) Icon(LineIcons.Check, str(R.string.perm_ok), tint = Nb.good, modifier = Modifier.size(20.dp))
    }
}

/** Los permisos y cómo está cada uno (D-345): en el asistente, en Ajustes y, una sola vez, al abrir la app. Cada uno se pide al tocarlo. */
@Composable
internal fun PermissionList(library: Library, player: Player) {
    val context = LocalContext.current
    val notifications = rememberAsk(Permissions.NOTIFICATIONS)
    val nearby = rememberAsk(Permissions.NEARBY) { player.permissionsChanged() }
    val returns = rememberReturns()   // al volver de los ajustes del teléfono se mira todo de nuevo
    val sources by remember { library.dao.sourceRows() }.collectAsState(null)
    val folders = sources?.filter { it.kind == SourceKind.LOCAL }
    var picks by remember { mutableIntStateOf(0) }
    val lost by produceState<List<Pair<SourceRow, Folder>>?>(null, folders, returns, picks) {
        value = folders?.map { it to Permissions.folder(context, it.root) }?.filter { it.second != Folder.OK }
    }
    // [Library.addLocalFolder] reconoce la que ya estaba y solo le renueva el permiso.
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri: Uri? ->
        if (uri != null) { library.addLocalFolder(uri); picks++ }
    }
    GlassGroup(Modifier.fillMaxWidth()) {
        val on = remember(returns, notifications) { Permissions.notificationsOn(context) }
        val ask = Permissions.asksNotifications() && !notifications.granted && !notifications.blocked
        PermissionRow(LineIcons.Info, str(R.string.perm_notifications), str(if (on) R.string.perm_notifications_on else R.string.perm_notifications_ask), first = true, good = on,
            action = if (on) null else str(if (ask) R.string.allow else R.string.perm_open)) {
            if (ask) notifications.request()
            else Permissions.open(context, Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName))
        }
        val battery = remember(returns) { Permissions.battery(context) }
        PermissionRow(LineIcons.Clock, str(R.string.perm_battery), str(when (battery) {
            Battery.FREE -> R.string.perm_battery_free
            Battery.NORMAL -> R.string.perm_battery_normal
            Battery.RESTRICTED -> R.string.perm_battery_bad
        }), good = battery != Battery.RESTRICTED, bad = battery == Battery.RESTRICTED,
            action = str(R.string.perm_open).takeIf { battery == Battery.RESTRICTED }) { Permissions.open(context) }
        if (Permissions.hasNearby(context)) PermissionRow(LineIcons.Bluetooth, str(R.string.perm_nearby),
            str(if (nearby.granted) R.string.perm_nearby_on else R.string.perm_nearby_ask), good = nearby.granted,
            action = if (nearby.granted) null else str(if (nearby.blocked) R.string.perm_open else R.string.allow), onClick = nearby.request)
        val broken = lost
        if (folders == null || broken == null) PermissionRow(LineIcons.Folder, str(R.string.perm_folders), str(R.string.loading))
        else if (broken.isEmpty()) PermissionRow(LineIcons.Folder, str(R.string.perm_folders),
            if (folders.isEmpty()) str(R.string.perm_folders_none) else qty(R.plurals.perm_folders_ok, folders.size), good = true)
        else broken.forEach { (s, state) ->
            PermissionRow(LineIcons.Folder, str(R.string.perm_folders),
                str(if (state == Folder.DENIED) R.string.perm_folder_denied else R.string.perm_folder_missing, phoneFolder(s.root)), bad = true,
                action = str(R.string.perm_choose)) { picker.launch(Uri.parse(s.root)) }
        }
        PermissionRow(LineIcons.Dac, str(R.string.perm_dac), str(R.string.perm_dac_body))
    }
}

/** Tú › Permisos. */
@Composable
internal fun PermissionsPage(library: Library, player: Player, onBack: () -> Unit) = SubPage(str(R.string.perm_title), onBack) {
    item { PermissionList(library, player) }
    item { Text(str(R.string.perm_page_foot), style = NbType.sub, modifier = Modifier.padding(horizontal = 6.dp)) }
}

/** La hoja que sale una sola vez, al abrir la app, a quien ya la usaba y le falta algo. */
@Composable
private fun PermissionsSheet(library: Library, player: Player) {
    val sheets = LocalSheets.current
    SheetTitle(str(R.string.perm_once_title))
    SheetText(str(R.string.perm_once_body))
    PermissionList(library, player)
    PrimaryButton(str(R.string.close), { sheets.close() }, Modifier.fillMaxWidth())
}

/** Abre [PermissionsSheet] si corresponde: con el asistente ya pasado, si falta algo, si nunca se mostró y si no hay otra cosa abierta. */
@Composable
internal fun PermissionsOnce(library: Library, player: Player, ui: UiSettings, sheets: Sheets) {
    val context = LocalContext.current
    LaunchedEffect(Unit) {
        // Quien lo tiene pendiente los ve en el asistente. Se decide con lo guardado antes de esta vez, no al terminarlo.
        if (!ui.setupDone && !ui.setupSkipped || Permissions.shown(context)) return@LaunchedEffect
        val folders = withContext(Dispatchers.IO) { library.dao.sources().filter { it.kind == SourceKind.LOCAL }.map { it.root } }
        if (!Permissions.missing(context, folders) || sheets.open || ui.setupOpen) return@LaunchedEffect
        Permissions.noteShown(context)
        sheets.show { PermissionsSheet(library, player) }
    }
}
