package app.nimbeat

import android.Manifest
import android.content.ComponentName
import android.os.Looper
import app.nimbeat.library.DownloadState
import app.nimbeat.playback.PlaybackService
import app.nimbeat.player.BtStage
import app.nimbeat.ui.Permissions
import app.nimbeat.ui.UiText
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.util.ReflectionHelpers

/** Las notificaciones se piden una sola vez: al descargar (D-141) o en la lista de permisos (D-345), nunca en las dos. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "es")
class MainActivityTest {
    private val app = RuntimeEnvironment.getApplication() as NimbeatApp
    private val activity = Robolectric.buildActivity(MainActivity::class.java)

    @Before fun withoutTheService() = shadowOf(app).declareComponentUnbindable(ComponentName(app, PlaybackService::class.java))   // aquí no hace falta
    @After fun close() { runCatching { activity.destroy() }; app.player.cancelBackgroundWorkForTest(); UiText.res = null }

    private fun settle() = repeat(20) { shadowOf(Looper.getMainLooper()).idle(); Thread.sleep(5) }
    private fun download() {
        ReflectionHelpers.getField<MutableStateFlow<DownloadState>>(app.library.downloads, "_state").value = DownloadState(queued = 1)
        settle()
    }
    private fun requested() = shadowOf(activity.get()).lastRequestedPermission?.requestedPermissions?.toList()

    @Test fun theFirstDownloadAsks() {
        activity.create(); settle()
        assertNull(requested())
        download()
        assertEquals(listOf(Manifest.permission.POST_NOTIFICATIONS), requested())
    }

    @Test fun notIfItWasOfferedInTheListMeanwhile() {
        activity.create(); settle()
        Permissions.noteShown(app)
        download()
        assertNull(requested())
    }

    /** El permiso se dio en los ajustes del teléfono: al volver, el reproductor reconoce los audífonos con su dirección. */
    @Test fun comingBackFromTheSettingsTellsThePlayer() {
        BtStage.forbid(); BtStage.connect(BtStage.MASKED)
        activity.create().start().resume(); settle()
        fun keys() = app.player.localOutputs.map { it.key }
        assertEquals(true, "bt:" + BtStage.MASKED in keys())
        activity.pause()
        BtStage.allow(); BtStage.connect(BtStage.ADDRESS, tell = false); settle()
        assertEquals("sin volver no se sabe", false, BtStage.KEY in keys())
        activity.resume(); settle()
        assertEquals(true, BtStage.KEY in keys())
    }

    @Test fun norAfterAnEarlierNo() {
        Permissions.noteAsked(app, Permissions.NOTIFICATIONS)
        activity.create(); download()
        assertNull(requested())
    }
}
