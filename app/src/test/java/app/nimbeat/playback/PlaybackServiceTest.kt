package app.nimbeat.playback

import android.app.Notification
import android.app.NotificationManager
import android.content.ComponentName
import android.content.Intent
import android.media.AudioManager
import android.net.Uri
import android.os.Bundle
import android.os.Looper
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.MediaController
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionToken
import app.nimbeat.NimbeatApp
import app.nimbeat.library.Playable
import app.nimbeat.player.Player
import app.nimbeat.player.PlayerStartTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ServiceController
import org.robolectric.annotation.Config
import java.io.File
import java.util.concurrent.TimeUnit

/**
 * D-298: el servicio con su sesión de verdad (y el motor de mentira de [PlayerStartTest]). Sin permisos para la
 * notificación no hay primer plano, y Android congela la app a mitad de canción.
 */
@OptIn(UnstableApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "es", instrumentedPackages = ["app.nimbeat.engine"],
    shadows = [PlayerStartTest.FakeEngine::class, PlayerStartTest.FakeUsb::class, PlayerStartTest.FakeAudio::class])
class PlaybackServiceTest {
    private val context = RuntimeEnvironment.getApplication()
    private val app get() = context as NimbeatApp
    private val notifications = shadowOf(context.getSystemService(NotificationManager::class.java))
    private lateinit var service: ServiceController<PlaybackService>
    private lateinit var controller: MediaController

    @Before fun setUp() {
        PlayerStartTest.Bench.reset()
        shadowOf(context.getSystemService(AudioManager::class.java)).setNextFocusRequestResponse(AudioManager.AUDIOFOCUS_REQUEST_GRANTED)
        service = Robolectric.buildService(PlaybackService::class.java).create()
        val name = ComponentName(context, PlaybackService::class.java)
        shadowOf(context).setComponentNameAndServiceForBindService(name,
            service.get().onBind(Intent(MediaSessionService.SERVICE_INTERFACE).setComponent(name)))
        val connecting = MediaController.Builder(context, SessionToken(context, name)).buildAsync()
        until("el controlador conecta") { connecting.isDone }
        controller = connecting.get()
    }

    @After fun tearDown() {
        controller.release()
        service.destroy()
        app.player.cancelBackgroundWorkForTest()
    }

    private fun until(what: String, cond: () -> Boolean) {
        val end = System.currentTimeMillis() + 10_000
        while (!cond()) {
            shadowOf(Looper.getMainLooper()).idleFor(50, TimeUnit.MILLISECONDS)
            if (System.currentTimeMillis() > end) throw AssertionError("No llegó: $what\n${app.player.message}\n${app.player.log.joinToString("\n")}")
            Thread.sleep(2)
        }
    }

    private val shown: Notification? get() = notifications.allNotifications.singleOrNull()
    private val foreground get() = shadowOf(service.get()).run { lastForegroundNotification != null && !isForegroundStopped }
    private fun Notification.title() = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()
    private fun Notification.buttons() = actions.orEmpty().map { it.title.toString() }

    private fun play() {
        app.player.setQueue((1..3).map { n ->
            val uri = Uri.fromFile(File.createTempFile("pista$n", ".flac").apply { deleteOnExit() })
            Player.Track(uri, "Canción $n.flac", "", info = Playable(n.toLong(), uri.toString(), "Canción $n", "", "", null, 200_000, ""))
        })
        until("suena, con la notificación en primer plano") {
            app.player.playing && !app.player.busy && foreground && shown?.title() == "Canción 1"
        }
    }

    @Test fun laNotificacionSigueALaMusica() {
        play()
        until("el controlador ve la cola") { controller.mediaItemCount == 3 && controller.playWhenReady }
        until("el botón Me gusta") { shown?.buttons()?.contains("Me gusta") == true }
        assertTrue(controller.availableSessionCommands.commands.any { it.customAction == "app.nimbeat.LIKE" })

        assertTrue(controller.isCommandAvailable(androidx.media3.common.Player.COMMAND_SEEK_TO_NEXT))
        controller.seekToNext()
        until("la segunda canción") { app.player.index == 1 && !app.player.busy && shown?.title() == "Canción 2" }
        assertTrue("sigue en primer plano al cambiar de canción", foreground)

        assertTrue(controller.isCommandAvailable(androidx.media3.common.Player.COMMAND_PLAY_PAUSE))
        controller.pause()
        until("en pausa") { app.player.paused && !controller.playWhenReady }
        assertEquals("en pausa la notificación sigue", "Canción 2", shown?.title())

        controller.stop()
        until("al detener, la notificación se quita") { !app.player.playing && notifications.allNotifications.isEmpty() }
        assertFalse(foreground)
    }

    @Test fun meGustaSoloParaLosControladoresDeConfianza() {
        val session = service.get().sessions.single()
        val like = SessionCommand("app.nimbeat.LIKE", Bundle.EMPTY)
        val callback = AutoLibraryCallback(AutoBrowser(app.library), mapOf(like to {})) { _, _ -> }
        fun connect(trusted: Boolean) = callback.onConnect(session,
            MediaSession.ControllerInfo.createTestOnlyControllerInfo("otra.app", 1, 2, 1, 1, trusted, Bundle.EMPTY, false))
        val trusted = connect(true)
        val other = connect(false)
        assertTrue(trusted.availableSessionCommands.contains(like))
        assertTrue(trusted.availablePlayerCommands.contains(androidx.media3.common.Player.COMMAND_PLAY_PAUSE))
        assertFalse(other.availableSessionCommands.contains(like))
        assertFalse(other.availablePlayerCommands.contains(androidx.media3.common.Player.COMMAND_PLAY_PAUSE))
        callback.release()
    }
}
