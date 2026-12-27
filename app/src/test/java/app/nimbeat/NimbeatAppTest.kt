package app.nimbeat

import android.os.Looper
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "es")
class NimbeatAppTest {
    /** Android puede abrir la app sin pantalla ni servicio (una descarga pendiente): el reproductor se crea igual, sin cerrarse. */
    @Test fun startsWithoutAScreen() {
        val app = RuntimeEnvironment.getApplication() as NimbeatApp
        java.io.File(app.filesDir, "last_crash.txt").delete()
        val seen = mutableListOf<Throwable>()
        val before = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { t, e -> seen += e; before?.uncaughtException(t, e) }
        try {
            repeat(5) { runCatching { shadowOf(Looper.getMainLooper()).idle() }.onFailure { seen += it }; Thread.sleep(5) }
        } finally {
            Thread.setDefaultUncaughtExceptionHandler(before)
        }
        assertNull("$seen", seen.firstOrNull())
        assertNull(app.lastCrash())
        app.player.cancelBackgroundWorkForTest()
    }
}
