package app.nimbeat.ui

import android.Manifest
import android.app.Activity
import android.app.ActivityManager
import android.app.NotificationManager
import android.content.Intent
import android.content.pm.PackageManager
import android.database.MatrixCursor
import android.net.Uri
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.performSemanticsAction
import app.nimbeat.R
import app.nimbeat.library.Library
import app.nimbeat.library.MemoryCredentials
import app.nimbeat.library.db.SourceEntity
import app.nimbeat.library.db.SourceKind
import app.nimbeat.player.Player
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.util.ReflectionHelpers
import java.io.File

/** Los permisos (D-345): cómo se ve cada uno, qué abre, y cuándo se muestran solos. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "es-w360dp-h760dp-xxhdpi", application = android.app.Application::class)
class PermissionsTest {
    @OptIn(androidx.compose.ui.test.ExperimentalTestApi::class)
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>(effectContext = kotlinx.coroutines.test.StandardTestDispatcher())

    private lateinit var library: Library
    private lateinit var player: Player
    private val app get() = shadowOf(compose.activity.application)
    private val screen get() = shadowOf(compose.activity)

    @Before fun prepare() {
        library = Library(compose.activity, "clave", MemoryCredentials())
        player = Player(compose.activity)
        shadowOf(compose.activity.packageManager).setSystemFeature(PackageManager.FEATURE_BLUETOOTH, true)
    }
    @After fun close() { player.cancelBackgroundWorkForTest(); UiText.res = null }

    private fun r(id: Int, vararg args: Any) = if (args.isEmpty()) compose.activity.getString(id) else compose.activity.getString(id, *args)
    private fun has(m: SemanticsMatcher) = compose.onAllNodes(m).fetchSemanticsNodes().isNotEmpty()
    private fun has(t: String) = has(hasText(t, substring = true))
    private fun wait(what: String, done: () -> Boolean) {
        val end = System.currentTimeMillis() + 15_000
        while (true) {
            compose.waitForIdle(); shadowOf(android.os.Looper.getMainLooper()).idle()
            if (done()) return
            if (System.currentTimeMillis() > end) throw AssertionError("No se cumplió: $what")
            compose.mainClock.advanceTimeBy(50); Thread.sleep(10)
        }
    }
    private fun seen(t: String) = wait("ver «$t»") { has(t) }
    private fun rest() = repeat(25) { compose.mainClock.advanceTimeBy(100); shadowOf(android.os.Looper.getMainLooper()).idle(); compose.waitForIdle(); Thread.sleep(10) }
    /** La fila [title] y lo que ofrece: su enlace, o null si no hay nada que hacer. */
    private fun offer(title: Int, action: Int) = has(hasText(r(title)) and hasText(r(action)) and hasClickAction())
    private fun tap(title: Int) {
        wait("poder tocar ${r(title)}") { has(hasText(r(title)) and hasClickAction()) }
        compose.onNode(hasText(r(title)) and hasClickAction()).performSemanticsAction(SemanticsActions.OnClick); compose.waitForIdle()
    }
    private fun answer(yes: Boolean, askAgain: Boolean = true) {
        val asked = screen.lastRequestedPermission
        val p = asked.requestedPermissions.single()   // de a uno
        if (yes) app.grantPermissions(p)
        shadowOf(compose.activity.packageManager).setShouldShowRequestPermissionRationale(p, !yes && askAgain)
        // Android da el pedido por terminado antes de contestar; si no, el siguiente se responde solo y vacío.
        ReflectionHelpers.setField(Activity::class.java, compose.activity, "mHasCurrentPermissionsRequest", false)
        compose.runOnUiThread { @Suppress("DEPRECATION") compose.activity.onRequestPermissionsResult(asked.requestCode, arrayOf(p), intArrayOf(if (yes) 0 else -1)) }
        compose.waitForIdle()
    }
    private fun shot(name: String) {
        repeat(12) { compose.mainClock.advanceTimeBy(100); compose.waitForIdle() }
        val view = compose.activity.window.decorView
        val image = android.graphics.Bitmap.createBitmap(view.width, view.height, android.graphics.Bitmap.Config.ARGB_8888).also { view.draw(android.graphics.Canvas(it)) }
        File("build/screens").apply { mkdirs() }.resolve("$name.png").outputStream().use { image.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
    }
    private fun folder(name: String): String {
        val root = "content://com.android.externalstorage.documents/tree/primary%3A$name"
        val t = Thread { library.dao.insertSource(SourceEntity(kind = SourceKind.LOCAL, name = name, root = root)) }.apply { start() }; t.join()
        return root
    }
    private fun page() { compose.setContent { NimbeatTheme { Box(Modifier.fillMaxSize().background(Nb.bg)) { PermissionsPage(library, player, onBack = {}) } } }; compose.waitForIdle() }
    private fun ui() = UiSettings(compose.activity)
    private fun open(ui: UiSettings) { compose.setContent { NimbeatTheme { RootScreen(library, player, ui, onCopy = {}, onShare = {}, checkPermissions = true) } }; compose.waitForIdle() }

    // ---------------------------------------------------------------- la lista

    @Test fun notificationsAreRequestedAndAYesIsSeen() {
        page()
        seen(r(R.string.perm_notifications_ask))
        shot("74-permisos")
        assertNull("nada se pide solo", screen.lastRequestedPermission)
        tap(R.string.perm_notifications)
        assertEquals(Manifest.permission.POST_NOTIFICATIONS, screen.lastRequestedPermission.requestedPermissions.single())
        answer(yes = true)
        seen(r(R.string.perm_notifications_on))
    }

    @Test fun aNoForGoodLeadsToTheSettings() {
        page()
        tap(R.string.perm_notifications); answer(yes = false)
        wait("se puede volver a pedir") { offer(R.string.perm_notifications, R.string.allow) }
        tap(R.string.perm_notifications); answer(yes = false, askAgain = false)
        wait("queda el ajuste") { offer(R.string.perm_notifications, R.string.perm_open) }
        tap(R.string.perm_notifications)
        assertEquals(Settings.ACTION_APP_NOTIFICATION_SETTINGS, app.nextStartedActivity.action)
    }

    /** Cerrar la pregunta sin contestar no es un «no»: se ofrece de nuevo. Si vuelve a pasar, los ajustes, que siempre sirven. */
    @Test fun closingTheQuestionIsNotANo() {
        page()
        tap(R.string.perm_nearby); answer(yes = false, askAgain = false)
        rest()
        assertTrue("se puede volver a pedir", offer(R.string.perm_nearby, R.string.allow))
        tap(R.string.perm_nearby); answer(yes = false, askAgain = false)
        wait("los ajustes") { offer(R.string.perm_nearby, R.string.perm_open) }
        tap(R.string.perm_nearby)
        assertEquals(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, app.nextStartedActivity.action)
    }

    /** Cerrarla y después decir que no una vez: Android todavía la muestra. */
    @Test fun closingItAndThenANoStillAsks() {
        page()
        tap(R.string.perm_nearby); answer(yes = false, askAgain = false)
        tap(R.string.perm_nearby); answer(yes = false, askAgain = true); rest()
        assertTrue(offer(R.string.perm_nearby, R.string.allow))
        tap(R.string.perm_nearby); answer(yes = false, askAgain = false)
        wait("queda el ajuste") { offer(R.string.perm_nearby, R.string.perm_open) }
    }

    /** Un ajuste que este teléfono no tiene: se abre la ficha de la app, y si tampoco se puede, no se cierra. */
    @Test fun aMissingSettingsScreenDoesNotCloseTheApp() {
        app.checkActivities(true)
        Permissions.open(compose.activity, Intent("no.existe"))
        assertNull(app.nextStartedActivity)
        val details = Permissions.details(compose.activity)
        val name = android.content.ComponentName("com.android.settings", "Ficha")
        shadowOf(compose.activity.packageManager).run {
            addActivityIfNotPresent(name)
            addIntentFilterForActivity(name, android.content.IntentFilter(details.action).apply { addCategory(Intent.CATEGORY_DEFAULT); addDataScheme("package") })
        }
        Permissions.open(compose.activity, Intent("no.existe"))
        assertEquals(details.action, app.nextStartedActivity.action)
    }

    /** Volver de los ajustes del teléfono actualiza la lista sin salir de ella. */
    @Test fun comingBackFromTheSettingsLooksAgain() {
        page()
        wait("falta") { offer(R.string.perm_notifications, R.string.allow) }
        app.grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        compose.activityRule.scenario.moveToState(androidx.lifecycle.Lifecycle.State.STARTED)
        compose.activityRule.scenario.moveToState(androidx.lifecycle.Lifecycle.State.RESUMED)
        seen(r(R.string.perm_notifications_on))
    }

    @Test fun nearbyDevicesSayWhatForAndTellThePlayer() {
        page()
        seen(r(R.string.perm_nearby_ask))
        tap(R.string.perm_nearby)
        assertEquals(Manifest.permission.BLUETOOTH_CONNECT, screen.lastRequestedPermission.requestedPermissions.single())
        answer(yes = true)
        seen(r(R.string.perm_nearby_on))
        assertTrue(player.btAllowed())
    }

    @Test fun onlyARestrictedBatteryIsAProblem() {
        page()
        seen(r(R.string.perm_battery_normal))
        assertFalse(offer(R.string.perm_battery, R.string.perm_open))
    }
    @Test fun aRestrictedBatteryOpensTheAppSettings() {
        shadowOf(compose.activity.getSystemService(ActivityManager::class.java)).setBackgroundRestricted(true)
        page()
        seen(r(R.string.perm_battery_bad))
        tap(R.string.perm_battery)
        val i = app.nextStartedActivity
        assertEquals(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, i.action)
        assertEquals("package:${compose.activity.packageName}", i.dataString)
    }

    @Test fun withoutFoldersThereIsNothingToDo() { page(); seen(r(R.string.perm_folders_none)) }

    @Test fun aFolderWithoutAccessIsChosenAgain() {
        val root = folder("Music")
        page()
        seen(r(R.string.perm_folder_denied, phoneFolder(root)))
        tap(R.string.perm_folders)
        assertEquals(Intent.ACTION_OPEN_DOCUMENT_TREE, screen.nextStartedActivityForResult.intent.action)
    }

    /** Una carpeta que responde está bien; una con permiso que no aparece (sin la tarjeta), no. */
    class Documents : android.content.ContentProvider() {
        companion object { @Volatile var onMain = 0; @Volatile var elsewhere = 0 }
        override fun onCreate() = true.also { onMain = 0; elsewhere = 0 }
        override fun query(uri: Uri, p: Array<out String>?, s: String?, a: Array<out String>?, o: String?) =
            MatrixCursor(arrayOf("document_id")).apply { if ("Music" in uri.toString()) addRow(arrayOf("primary:Music")) }
                .also { if (android.os.Looper.myLooper() == android.os.Looper.getMainLooper()) onMain++ else elsewhere++ }
        override fun getType(uri: Uri): String? = null
        override fun insert(uri: Uri, v: android.content.ContentValues?): Uri? = null
        override fun delete(uri: Uri, s: String?, a: Array<out String>?) = 0
        override fun update(uri: Uri, v: android.content.ContentValues?, s: String?, a: Array<out String>?) = 0
    }
    @Test fun foldersAreCheckedForReal() {
        Robolectric.setupContentProvider(Documents::class.java, "com.android.externalstorage.documents")
        val music = folder("Music"); val card = folder("Tarjeta")
        listOf(music, card).forEach { compose.activity.contentResolver.takePersistableUriPermission(Uri.parse(it), Intent.FLAG_GRANT_READ_URI_PERMISSION) }
        assertEquals(Folder.OK, runBlocking { Permissions.folder(compose.activity, music) })
        assertEquals(Folder.MISSING, runBlocking { Permissions.folder(compose.activity, card) })
        page()
        seen(r(R.string.perm_folder_missing, phoneFolder(card)))
        assertFalse(has(phoneFolder(music)))
        assertEquals("en el hilo de la pantalla, una tarjeta lenta la congelaría", 0, Documents.onMain)
        assertTrue(Documents.elsewhere >= 4)
    }

    // Lo que no existe en una versión de Android no se nombra ni se pide.
    @Test @Config(sdk = [28]) fun android9() { page(); seen(r(R.string.perm_notifications_on)); assertFalse(has(r(R.string.perm_nearby))) }
    @Test @Config(sdk = [31]) fun android12() { page(); seen(r(R.string.perm_notifications_on)); assertTrue(offer(R.string.perm_nearby, R.string.allow)) }
    @Test @Config(sdk = [33]) fun android13() { page(); wait("pedir") { offer(R.string.perm_notifications, R.string.allow) }; assertTrue(offer(R.string.perm_nearby, R.string.allow)) }
    @Test @Config(sdk = [28]) fun android9WithNotificationsOffOpensTheSettings() {
        shadowOf(compose.activity.getSystemService(NotificationManager::class.java)).setNotificationsEnabled(false)
        page()
        tap(R.string.perm_notifications)
        assertEquals(Settings.ACTION_APP_NOTIFICATION_SETTINGS, app.nextStartedActivity.action)
    }

    /** Con la letra al doble, los textos bajan de línea y nada se sale. */
    @Test @Config(qualifiers = "es-w320dp-h700dp-xhdpi", fontScale = 2f) fun bigText() {
        page()
        seen(r(R.string.perm_notifications_ask))
        shot("75-permisos-letra-grande")
        assertTrue(compose.onNode(hasText(r(R.string.perm_notifications)) and hasClickAction()).isDisplayed())
    }

    // ---------------------------------------------------------------- al abrir la app

    @Test fun whoFinishedSetupSeesItOnce() {
        val ui = ui().apply { finishSetup() }
        open(ui)
        seen(r(R.string.perm_once_title))
        assertNull(screen.lastRequestedPermission)
        shot("76-permisos-una-vez")
        assertTrue(Permissions.shown(compose.activity))
    }

    /** Con otra hoja ya abierta no se pone encima, y queda para la próxima vez. */
    @Test fun itDoesNotCoverAnotherSheet() {
        val sheets = Sheets()
        val ui = ui().apply { finishSetup() }
        sheets.show { SheetText("Otra hoja") }
        val other = sheets.content
        compose.setContent { NimbeatTheme { Box(Modifier.fillMaxSize()) { PermissionsOnce(library, player, ui, sheets); SheetOverlay(sheets) } } }
        seen("Otra hoja"); rest()
        assertTrue(sheets.content === other)
        assertFalse(Permissions.shown(compose.activity))
    }

    @Test fun itIsNotShownTwice() {
        Permissions.noteShown(compose.activity)
        open(ui().apply { finishSetup() }); rest()
        assertFalse(has(r(R.string.perm_once_title)))
    }

    @Test fun withNothingMissingItIsNotShownNorSpent() {
        app.grantPermissions(Manifest.permission.POST_NOTIFICATIONS, Manifest.permission.BLUETOOTH_CONNECT)
        open(ui().apply { finishSetup() }); rest()
        assertFalse(has(r(R.string.perm_once_title)))
        assertFalse(Permissions.shown(compose.activity))
    }

    /** Un «no» ya dado no se vuelve a preguntar, tampoco el que se dio al descargar (D-141). */
    @Test fun anEarlierNoIsRespected() {
        compose.activity.getSharedPreferences("ui", Activity.MODE_PRIVATE).edit().putBoolean("askedNotifications", true).commit()
        app.grantPermissions(Manifest.permission.BLUETOOTH_CONNECT)
        open(ui().apply { finishSetup() }); rest()
        assertFalse(has(r(R.string.perm_once_title)))
    }

    @Test fun aNewUserSeesItInTheSetupAndNotOnTop() {
        val ui = ui()
        open(ui)
        seen(r(R.string.setup_start)); rest()
        assertFalse(has(r(R.string.perm_once_title)))
        compose.runOnUiThread { ui.changeSetupStep(5) }
        seen(r(R.string.perm_setup_title))
        shot("77-permisos-asistente")
        assertNull(screen.lastRequestedPermission)
        wait("anotado") { Permissions.shown(compose.activity) }
        compose.runOnUiThread { ui.finishSetup() }; rest()
        assertFalse(has(r(R.string.perm_once_title)))
    }
}
