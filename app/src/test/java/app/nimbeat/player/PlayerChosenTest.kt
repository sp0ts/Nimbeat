package app.nimbeat.player

import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.net.Uri
import android.os.ParcelFileDescriptor
import app.nimbeat.R
import app.nimbeat.library.Playable
import app.nimbeat.playback.SessionPlayer
import app.nimbeat.player.Player.VolumeMode
import app.nimbeat.player.PlayerStartTest.Bench
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.AudioDeviceInfoBuilder
import org.robolectric.util.ReflectionHelpers
import java.io.File
import java.io.IOException
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/** D-344: mientras la canción elegida llega de la nube, la anterior sigue sonando. Lo que la calle vale para las dos. */
class PlayerChosenTest : PlayerRig() {
    private val files = songs(4).map { it.uri }
    @Volatile private var hold: CountDownLatch? = null
    @Volatile private var fault: (Int) -> Exception? = { null }
    private val fetched = java.util.Collections.synchronizedList(mutableListOf<Int>())

    @After fun letGo() { hold?.countDown() }

    /** Suena la primera de cuatro canciones de la nube: en el DAC, o donde prepare [place]. */
    private fun cloud(place: () -> Unit = { plugDac(); profile(VolumeMode.SOFTWARE, bar(-30.0)) }) {
        hold?.countDown(); hold = null; fault = { null }; fetched.clear()
        Bench.reset(); focusAnswer(true)
        place()
        player = Player(context)
        player.openRemote = { u ->
            val i = u.lastPathSegment!!.toInt()
            fetched += i
            if (i == 2) hold?.await(60, TimeUnit.SECONDS)
            fault(i)?.let { throw it }
            ParcelFileDescriptor.open(File(files[i].path!!), ParcelFileDescriptor.MODE_READ_ONLY)
        }
        player.setQueue((0..3).map { Player.Track(Uri.parse("nube://1/$it"), "Nube $it", "", info = Playable(it + 1L, "nube://1/$it", "Nube $it", "", "", null, 200_000, "")) })
        until("música") { Bench.sounding && !player.busy }
        until("la siguiente") { Bench.next == 1 }
    }
    /** Se elige la 2 desde los 30 s, y tarda: suena todavía la 0. */
    private fun chosen(place: () -> Unit = { plugDac(); profile(VolumeMode.SOFTWARE, bar(-30.0)) }) {
        cloud(place)
        hold = CountDownLatch(1)
        player.playIndex(2, 30.0)
        until("pidiéndola") { fetched.count { it == 2 } == 1 }
        settle()
        assertTrue("suena la anterior mientras llega", Bench.sounding && player.busy && !player.playing)
        assertTrue(player.isActive())
    }
    private fun arrives() { hold!!.countDown(); hold = null }

    private fun assertWaits(why: String) {
        until("$why: abierta") { player.index == 2 && player.playing && !player.busy }
        live(1000)
        assertTrue("$why: en pausa", player.paused && !Bench.sounding && !player.isActive())
        assertEquals("$why: guardada", 2 to 30.0, player.savedSession()!!.let { it.second to it.third })
        assertEquals("$why: en su punto", listOf("seek 30.0"), Bench.calls.filter { it.startsWith("seek") })
    }

    @Test fun pauseSilencesTheOldAndTheChosenWaits() {
        chosen()
        val session = SessionPlayer(player)
        idle()
        assertTrue(session.playWhenReady)
        val from = Bench.sounds.size
        player.pause()
        assertFalse("en el acto", Bench.sounding)
        assertTrue(player.paused && !player.isActive())
        idle()
        assertFalse("la notificación también", session.playWhenReady)
        // Si Android cierra la app ahora, se retoma la elegida, no la otra en el punto de esta.
        assertEquals(2 to 30.0, player.savedSession()!!.let { it.second to it.third })
        live(3000)
        assertFalse(Bench.sounding)
        arrives()
        assertWaits("pausa")
        assertEquals("ni un instante", from, Bench.sounds.size)
        assertFalse(session.playWhenReady)
        player.play()
        until("la elegida") { Bench.sounding && Bench.track == 2 }
        assertTrue(session.playWhenReady)
    }

    @Test fun playBeforeItArrivesGoesOnWithTheChosen() {
        chosen()
        val from = Bench.sounds.size
        player.togglePause()
        settle()
        assertFalse(Bench.sounding)
        player.togglePause()
        settle()
        assertTrue(player.isActive() && !player.paused)
        assertFalse("la anterior no vuelve", Bench.sounding)
        arrives()
        until("la elegida") { Bench.sounding && player.index == 2 && !player.busy }
        assertEquals(from + 1, Bench.sounds.size)
        assertEquals(2, Bench.track)
    }

    /** Se elige la 2 desde el principio: el motor cambia de canción sin cerrar la salida, y mientras llega sigue con la 0. */
    private fun chosenInPlace(place: () -> Unit = { plugDac(); profile(VolumeMode.SOFTWARE, bar(-30.0)) }) {
        cloud(place)
        hold = CountDownLatch(1)
        player.playIndex(2)
        until("pidiéndola") { fetched.count { it == 2 } == 1 }
        settle()
        assertTrue("suena la anterior, sin cerrar la salida", Bench.sounding && player.playing && !player.busy)
    }
    private fun landsInPlace(why: String, from: Int) {
        arrives()
        until("$why: la elegida") { Bench.sounding && player.index == 2 && player.isActive() }
        drained()
        assertEquals("$why: ni un instante de la anterior", from + 1, Bench.sounds.size)
        assertEquals(why, 2, Bench.track)
        assertTrue("$why: sin cerrar la salida", "jump" in Bench.calls)
        closePlayer()
    }

    @Test fun playDoesNotBringBackTheOldOneWhileTheEngineChanges() = listOf("Reproducir", "el botón", "la notificación", "dos veces").forEach { how ->
        chosenInPlace()
        val session = SessionPlayer(player)
        val from = Bench.sounds.size
        repeat(if (how == "dos veces") 2 else 1) {
            player.pause(); settle()
            assertFalse(how, Bench.sounding || player.isActive())
            when (how) { "el botón" -> player.togglePause(); "la notificación" -> { idle(); session.play() }; else -> player.play() }
            live(3000)
            assertTrue("$how: se ve reproduciendo", player.isActive() && !player.paused)
            assertFalse("$how: la anterior no vuelve", Bench.sounding)
        }
        landsInPlace(how, from)
    }

    @Test fun hangingUpDoesNotBringBackTheOldOneEither() = listOf("al colgar", "Reproducir en la llamada").forEach { how ->
        chosenInPlace()
        val from = Bench.sounds.size
        focusAnswer(false)
        focusChange(AudioManager.AUDIOFOCUS_LOSS_TRANSIENT)
        settle()
        assertFalse(how, Bench.sounding || player.isActive())
        if (how != "al colgar") { player.play(); settle(); assertFalse(how, Bench.sounding) }
        focusAnswer(true)
        focusChange(AudioManager.AUDIOFOCUS_GAIN)
        live(1000)
        assertTrue(how, player.isActive())
        assertFalse("$how: la anterior no vuelve", Bench.sounding)
        landsInPlace(how, from)
    }

    /** Se pide otra canción durante la llamada, que ya había callado la de antes. */
    @Test fun choosingDuringACallDoesNotBringBackTheOldOne() {
        cloud()
        focusAnswer(false)
        focusChange(AudioManager.AUDIOFOCUS_LOSS_TRANSIENT); settle()
        assertFalse(Bench.sounding)
        val from = Bench.sounds.size
        hold = CountDownLatch(1)
        player.playIndex(2)
        until("pidiéndola") { fetched.count { it == 2 } == 1 }
        focusAnswer(true)
        focusChange(AudioManager.AUDIOFOCUS_GAIN); live(1000)
        assertFalse("la anterior no vuelve", Bench.sounding)
        landsInPlace("elegida en la llamada", from)
    }

    /** Un Reproducir anterior todavía esperaba el primer plano (D-344) cuando se eligió otra y se pausó: ya no suelta nada. */
    @Test fun anOldPlayThatWasWaitingDoesNotBringItBack() {
        cloud()
        player.pause(); settle()
        var front = false
        player.foreground = { front }
        player.play(); idle()
        assertFalse(Bench.sounding)
        val from = Bench.sounds.size
        hold = CountDownLatch(1)
        player.playIndex(2)
        until("pidiéndola") { fetched.count { it == 2 } == 1 }
        player.pause(); player.play()
        front = true
        live(3000)
        assertFalse("la anterior no vuelve", Bench.sounding)
        landsInPlace("espera vieja", from)
    }

    @Test fun pauseAgainOrAFailureStillCount() = listOf("Pausa otra vez", "no llega").forEach { how ->
        chosenInPlace()
        val from = Bench.sounds.size
        player.pause(); player.play(); settle()
        if (how == "no llega") fault = { if (it == 2) IOException("sin red") else null } else player.pause()
        arrives()
        until("$how: en la elegida") { player.index == 2 && !player.busy && !player.isActive() }
        live(1000); drained()
        assertEquals(how, from, Bench.sounds.size)
        assertFalse(how, player.isActive())
        fault = { null }
        player.play()
        until("$how: Reproducir") { Bench.sounding && Bench.track == 2 }
        closePlayer()
    }

    /** La primera vez intenta sin cerrar la salida, no puede, y la vuelve a pedir: en las dos esperas Pausa vale. */
    @Test fun pauseCountsInBothTries() = listOf(false, true).forEach { second ->
        cloud()
        hold = CountDownLatch(1)
        fault = { if (it == 2) IOException("sin red") else null }
        player.playIndex(2)
        until("pidiéndola") { fetched.count { it == 2 } == 1 }
        settle()
        if (second) {
            val again = CountDownLatch(1)
            hold!!.countDown(); hold = again
            until("otra vez") { fetched.count { it == 2 } == 2 }
            settle()
        }
        assertTrue(Bench.sounding)
        player.pause()
        assertFalse(Bench.sounding)
        arrives()
        until("en pausa ahí") { player.suspended && !player.busy }
        drained()
        assertTrue(player.index == 2 && !player.isActive() && !Bench.sounding)
        fault = { null }
        player.play()
        until("la elegida") { Bench.sounding && Bench.track == 2 }
        closePlayer()
    }

    @Test fun otherAppSilencesItToo() {
        chosen()
        focusChange(AudioManager.AUDIOFOCUS_LOSS)
        assertFalse(Bench.sounding)
        arrives()
        assertWaits("otra app")
        focusChange(AudioManager.AUDIOFOCUS_GAIN)
        live(1000)
        assertFalse("no vuelve sola", Bench.sounding)
        closePlayer()
        // Con el ajuste de seguir, sigue.
        chosen()
        player.changePauseOnOtherApp(false)
        focusChange(AudioManager.AUDIOFOCUS_LOSS)
        assertTrue(Bench.sounding)
        arrives()
        until("la elegida") { Bench.sounding && player.index == 2 }
    }

    @Test fun aCallSilencesItAndItGoesOnAfterwards() = listOf("cuelga antes de que llegue", "cuelga después", "sin seguir sola", "Pausa durante la llamada").forEach { how ->
        chosen()
        player.changeResumeAfterInterruption(how != "sin seguir sola")
        val from = Bench.sounds.size
        focusChange(AudioManager.AUDIOFOCUS_LOSS_TRANSIENT)
        assertFalse(how, Bench.sounding)
        assertTrue(how, player.paused && !player.isActive())
        settle()
        if (how == "cuelga antes de que llegue") {
            focusChange(AudioManager.AUDIOFOCUS_GAIN)
            settle()
            assertTrue(how, player.isActive())
            assertFalse("$how: la anterior no vuelve", Bench.sounding)
            arrives()
        } else {
            if (how == "Pausa durante la llamada") player.pause()
            arrives()
            assertWaits(how)
            focusChange(AudioManager.AUDIOFOCUS_GAIN)
        }
        if (how.startsWith("cuelga")) until("$how: la elegida") { Bench.sounding && player.index == 2 }
        else { live(1000); assertFalse(how, Bench.sounding); player.play(); until("$how: Reproducir") { Bench.sounding } }
        assertEquals(how, from + 1, Bench.sounds.size)
        assertEquals(how, 2, Bench.track)
        player.changeResumeAfterInterruption(true)
        closePlayer()
    }

    /** La llamada entra cuando la elegida todavía espera su turno: tampoco suena al llegarle. */
    @Test fun aCallWhileItWaitsItsTurn() {
        cloud()
        hold = CountDownLatch(1)
        player.playNext(listOf(Player.Track(Uri.parse("nube://1/2"), "Lenta", "")))   // entregar la siguiente ocupa el turno
        until("el turno ocupado") { fetched.count { it == 2 } == 1 }
        player.playIndex(3, 30.0)
        settle()
        focusChange(AudioManager.AUDIOFOCUS_LOSS_TRANSIENT)
        assertFalse(Bench.sounding)
        val from = Bench.sounds.size
        arrives()
        until("abierta") { player.index == 3 && player.playing && !player.busy }
        live(1000)
        assertTrue(player.paused && !Bench.sounding)
        focusChange(AudioManager.AUDIOFOCUS_GAIN)
        until("al colgar") { Bench.sounding && player.index == 3 }
        assertEquals(from + 1, Bench.sounds.size)
    }

    @Test fun withoutForegroundItIsSilentToo() {
        chosen()
        player.leftWithoutForeground("prueba")
        assertFalse(Bench.sounding)
        assertEquals(text(R.string.pl_no_background), player.message)
        arrives()
        assertWaits("sin primer plano")
    }

    /** La elegida no se pudo traer: la salida de la anterior se cierra, y el punto y lo que se ve son de la elegida. */
    @Test fun aSongThatCannotBeFetchedClosesTheOutput() {
        cloud()
        fault = { if (it == 2) IOException("sin red") else null }
        player.playIndex(2, 30.0)
        until("en pausa ahí") { player.suspended && !player.busy }
        val notice = player.message
        drained()
        assertEquals("la salida se cerró", null, Bench.out)
        assertTrue(player.index == 2 && !player.isActive() && notice != null)
        assertEquals(30.0, player.positionSeconds(), 1e-6)
        assertEquals(notice, player.message)
        assertEquals(2 to 30.0, player.savedSession()!!.let { it.second to it.third })
        fault = { null }
        player.play()
        until("la elegida") { Bench.sounding && Bench.track == 2 }
        assertEquals("seek 30.0", Bench.calls.last { it.startsWith("seek") })
    }

    /** Cerrarla puede tardar (el motor lee sin red): la pantalla ya está en pausa, y lo que se pida después espera su turno. */
    @Test fun closingThatOutputDoesNotHoldTheScreen() {
        cloud()
        fault = { if (it == 2) IOException("sin red") else null }
        val slow = CountDownLatch(1).also { Bench.stopping = it }
        player.playIndex(2, 30.0)
        until("en pausa ahí") { player.suspended && !player.busy }
        assertEquals(text(R.string.pl_cant_open_x, "Nube 2", text(R.string.pl_cloud_failed)), player.message)
        assertFalse(Bench.sounding || player.isActive())
        fault = { null }
        player.play()
        settle()
        assertTrue(player.isActive() && !Bench.sounding)
        slow.countDown()
        until("la elegida") { Bench.sounding && Bench.track == 2 }
    }

    /** Lo mismo al terminar la canción y no poder abrir ninguna de las que siguen. */
    @Test fun nothingLeftToOpenClosesTheOutput() {
        cloud()
        fault = { if (it >= 1) IOException("sin red") else null }
        Bench.gapless = false
        player.removeFromQueue(player.queue[3])
        player.playIndex(0, 1.0)
        until("falló la siguiente") { fetched.count { it == 1 } > 1 && !player.busy && Bench.sounding }
        Bench.finishTrack()
        until("en pausa") { player.suspended && !player.busy }
        drained()
        assertEquals(null, Bench.out)
        assertTrue(player.message!!.isNotEmpty())
    }

    /** Elegir otra salida en pausa: no queda el foco de audio, y el punto se guarda. */
    @Test fun choosingAnotherOutputInPauseLetsGoOfTheFocus() {
        cloud()
        Bench.position = 50.0
        until("en 50 s") { player.positionSeconds() == 50.0 }
        player.pause()
        settle()
        assertTrue(Bench.focus)
        Bench.position = 62.0   // el punto cambió desde la última vez que se guardó
        until("en 62 s") { player.positionSeconds() == 62.0 }
        shadowOf(am).setOutputDevices(listOf(AudioDeviceInfo.TYPE_BUILTIN_SPEAKER).map { AudioDeviceInfoBuilder.newBuilder().setType(it).build() })
        ReflectionHelpers.callInstanceMethod<Unit>(player, "refreshLocal", ReflectionHelpers.ClassParameter.from(android.hardware.usb.UsbDevice::class.java, Bench.dac))
        player.selectLocal(Player.SPEAKER)
        until("en el altavoz") { player.localKey == Player.SPEAKER && player.suspended && !player.busy }
        drained()
        assertFalse("sin foco", Bench.focus)
        assertEquals(0 to 62.0, player.savedSession()!!.let { it.second to it.third })
        assertFalse(player.isActive())
        player.play()
        until("sigue ahí") { Bench.sounding && Bench.out == "android" }
        assertEquals("seek 62.0", Bench.calls.last { it.startsWith("seek") })
    }

    // ------------------------------------------------------------ el aviso del volumen (D-340)

    /**
     * Entró una llamada mientras se abría una canción que pregunta por el volumen. Cada botón del aviso la hace sonar; con la llamada
     * todavía en curso, hace lo mismo que Reproducir: espera el foco y sigue al colgar.
     */
    private fun answersTheNotice(mode: VolumeMode, dsd: Boolean, offers: VolumeMode, press: () -> Unit) = listOf(true, false).forEach { hung ->
        cloud { plugDac(); profile(mode, bar(-30.0)); Bench.gapless = false }
        Bench.dsd = dsd; Bench.hardware = false
        hold = CountDownLatch(1)
        player.playIndex(2, 30.0)
        until("pidiéndola") { fetched.count { it == 2 } == 1 }
        focusAnswer(false)
        focusChange(AudioManager.AUDIOFOCUS_LOSS_TRANSIENT)
        arrives()
        until("pregunta") { player.index == 2 && !player.busy && player.loudAsk != null }
        assertEquals(offers, player.loudAsk)
        if (hung) { focusAnswer(true); focusChange(AudioManager.AUDIOFOCUS_GAIN); settle(); assertFalse("al colgar sigue preguntando", Bench.sounding) }
        press()
        if (!hung) {
            live(2000); drained()
            assertFalse("en la llamada, no", Bench.sounding)
            focusAnswer(true)
            focusChange(AudioManager.AUDIOFOCUS_GAIN)
        }
        until("suena (colgó antes: $hung)") { Bench.sounding && player.isActive() && !player.busy }
        assertEquals(2, Bench.track)
        assertNull(player.message)
        closePlayer()
    }
    @Test fun useSoftwareAfterACallSounds() = answersTheNotice(VolumeMode.AUTO, true, VolumeMode.SOFTWARE) { player.playSofter() }
    @Test fun useAutomaticAfterACallSounds() = answersTheNotice(VolumeMode.DAC, false, VolumeMode.AUTO) { player.playSofter() }
    @Test fun playLoudAfterACallSounds() = answersTheNotice(VolumeMode.AUTO, true, VolumeMode.SOFTWARE) { player.playLoud() }

    // ------------------------------------------------------------ se desconecta la salida mientras llega

    private fun out(type: Int, id: Int, name: String) = AudioDeviceInfoBuilder.newBuilder().setType(type).build().also {
        val port: Any = ReflectionHelpers.getField(it, "mPort")
        val base = Class.forName("android.media.AudioPort")
        fun set(field: String, value: Any) = base.getDeclaredField(field).apply { isAccessible = true }.set(port, value)
        set("mName", name)
        set("mHandle", Class.forName("android.media.AudioHandle").getDeclaredConstructor(Int::class.java).apply { isAccessible = true }.newInstance(id))
    }
    private val speaker by lazy { out(AudioDeviceInfo.TYPE_BUILTIN_SPEAKER, 2, "") }
    private val gone = mapOf("Bluetooth" to AudioDeviceInfo.TYPE_BLUETOOTH_A2DP, "cable" to AudioDeviceInfo.TYPE_WIRED_HEADPHONES, "DAC compartido" to AudioDeviceInfo.TYPE_USB_DEVICE)
        .mapValues { (name, type) -> out(type, 7, name) }
    private fun onAndroid(what: String): () -> Unit = {
        shadowOf(am).setOutputDevices(listOf(speaker, gone.getValue(what)))
        if (what == "DAC compartido") { plugDac(); profile(VolumeMode.AUTO, bar(-30.0), Player.Output.SHARED) }
    }
    private fun leaves(what: String) {
        val d = Bench.dac.takeIf { what == "DAC compartido" }
        if (d != null) Bench.dac = null
        shadowOf(am).removeOutputDevice(gone.getValue(what), true)
        d?.let(::tellDetached)
        idle()
    }
    private fun returns(what: String) {
        if (what == "DAC compartido") plugDac("/dev/bus/usb/001/009")
        shadowOf(am).addOutputDevice(gone.getValue(what), true)
        idle()
    }
    private val androidStarts get() = Bench.calls.count { it == "androidStart" }

    /** Los audífonos o el DAC se van: la anterior calla ya, y la elegida queda en pausa en su punto, sin pasar al parlante (D-343). */
    @Test fun unpluggingWhileTheChosenArrives() = gone.keys.forEach { what ->
        for (told in listOf(true, false)) for (setting in listOf(true, false)) {
            val case = "$what, ${if (told) "con" else "sin"} aviso de Android, ajuste $setting"
            chosen(onAndroid(what))
            player.changePauseOnDisconnect(setting)
            assertEquals(case, "android", Bench.out)
            val heard = Bench.sounds.size
            val starts = androidStarts
            if (told) {
                becomingNoisy(); idle()
                assertFalse("$case: calla en el acto", Bench.sounding)
                assertFalse(case, player.isActive())
            }
            leaves(what)
            assertFalse("$case: calla en el acto", Bench.sounding)
            arrives()
            until("$case: en pausa ahí") { player.suspended && !player.busy }
            drained()
            live(3000)
            assertTrue(case, player.index == 2 && !player.isActive() && player.message != null)
            assertEquals(case, 2 to 30.0, player.savedSession()!!.let { it.second to it.third })
            assertEquals("$case: no salta al parlante", starts, androidStarts)
            returns(what)
            live(2000)
            assertEquals("$case: al volver no suena sola", heard, Bench.sounds.size)
            player.play()
            until("$case: Reproducir sigue") { Bench.sounding && Bench.track == 2 }
            assertEquals(case, "seek 30.0", Bench.calls.last { it.startsWith("seek") })
            player.changePauseOnDisconnect(true)
            closePlayer()
        }
    }

    /** Vuelven antes de que llegue la canción, o la lista de Android no alcanzó a cambiar: igual queda en pausa. */
    @Test fun backBeforeItArrivesDoesNotSoundByItself() = gone.keys.forEach { what ->
        for (list in listOf(true, false)) for (setting in listOf(true, false)) {
            val case = "$what, la lista cambió $list, ajuste $setting"
            chosen(onAndroid(what))
            player.changePauseOnDisconnect(setting)
            val heard = Bench.sounds.size
            becomingNoisy(); idle()
            if (list) { leaves(what); returns(what) }
            arrives()
            until("$case: llegó") { !player.busy && player.index == 2 }
            drained()
            live(3000)
            assertEquals(case, heard, Bench.sounds.size)
            assertFalse(case, player.isActive())
            assertEquals(case, 2 to 30.0, player.savedSession()!!.let { it.second to it.third })
            player.play()
            until("$case: Reproducir") { Bench.sounding && Bench.track == 2 }
            player.changePauseOnDisconnect(true)
            closePlayer()
        }
    }

    /** Un corte sin que se desconecten (Android cambió el códec): calla lo que quedaba, y la elegida sí suena al llegar. */
    @Test fun aBlinkOfTheHeadphonesDoesNotCancelTheChosen() {
        chosen(onAndroid("Bluetooth"))
        leaves("Bluetooth")
        assertFalse(Bench.sounding)
        assertTrue("la elegida sigue en camino", player.isActive())
        returns("Bluetooth")
        assertFalse("la anterior no vuelve", Bench.sounding)
        arrives()
        until("la elegida") { Bench.sounding && Bench.track == 2 }
        assertNull(player.message)
    }

    @Test fun unpluggingTheExclusiveDacWhileTheChosenArrives() = listOf(true, false).forEach { back ->
        chosen()
        val heard = Bench.sounds.size
        unplugDac()
        idle()
        assertFalse("en el acto", Bench.sounding || player.isActive())
        assertEquals(text(R.string.pl_dac_disconnected), player.message)
        if (back) plugDac("/dev/bus/usb/001/009")
        arrives()
        until("llegó") { !player.busy && player.index == 2 }
        drained()
        live(3000)
        assertEquals("no suena sola (volvió: $back)", heard, Bench.sounds.size)
        assertEquals(2 to 30.0, player.savedSession()!!.let { it.second to it.third })
        assertEquals("no salta al parlante", 0, androidStarts)
        assertEquals(text(R.string.pl_dac_disconnected), player.message)
        if (!back) plugDac("/dev/bus/usb/001/009")
        player.play()
        until("Reproducir sigue") { Bench.sounding && Bench.track == 2 }
        assertNeverLouder(-30.0)
        assertNull(player.message)
        closePlayer()
    }

    /** Se desconecta, se conecta otra vez, se pide música y se vuelve a desconectar, todo antes de que llegue la canción. */
    @Test fun unpluggingTheDacTwiceWhileTheChosenArrives() {
        chosen()
        val heard = Bench.sounds.size
        unplugDac(); idle()
        plugDac("/dev/bus/usb/001/008")
        player.play(); idle()
        assertTrue(player.isActive())
        unplugDac(); idle()
        assertFalse(player.isActive())
        plugDac("/dev/bus/usb/001/009")
        arrives()
        until("llegó") { !player.busy && player.index == 2 }
        drained()
        live(3000)
        assertEquals("no suena sola", heard, Bench.sounds.size)
        assertEquals(0, androidStarts)
        player.play()
        until("Reproducir sigue") { Bench.sounding && Bench.track == 2 && Bench.out == "usb" }
    }

    /** Lo mismo, eligiendo otra en vez de Reproducir: la app todavía no se enteró de que el DAC volvió, pero la que se abre es para él. */
    @Test fun unpluggingTheDacTwiceWithTwoSongsWaiting() {
        chosen()
        val heard = Bench.sounds.size
        unplugDac(); idle()
        plugDac("/dev/bus/usb/001/008")
        player.playIndex(3, 30.0); idle()
        assertTrue(player.isActive())
        unplugDac(); idle()
        assertFalse(player.isActive())
        arrives()
        until("llegó") { !player.busy && player.index == 3 }
        drained(); live(3000)
        assertEquals("ni en el parlante", heard, Bench.sounds.size)
        assertFalse(player.isActive())
    }

    // ------------------------------------------------------------ Detener y Reproducir enseguida, con un motor lento

    /** Detener y Reproducir mientras el motor todavía se detiene: la canción espera su turno, y se pidió para la salida de ahora. */
    private fun stoppedAndAskedAgain(place: () -> Unit) {
        cloud(place)
        Bench.stopping = CountDownLatch(1)
        player.stop(); settle()
        player.play(); settle()
        assertTrue("se ve que va a sonar", player.isActive() && !Bench.sounding)
    }
    private fun stops() { Bench.stopping!!.countDown(); Bench.stopping = null }

    @Test fun unpluggingWhileTheEngineStopsLeavesItPaused() = gone.keys.forEach { what ->
        for (told in listOf(true, false)) for (back in listOf(true, false)) {
            val case = "$what, ${if (told) "con" else "sin"} aviso, vuelve=$back"
            stoppedAndAskedAgain(onAndroid(what))
            val heard = Bench.sounds.size
            val starts = androidStarts
            if (told) { becomingNoisy(); idle() }
            leaves(what)
            val lost = told || what == "DAC compartido"   // el cable del DAC siempre avisa
            assertEquals("$case: se ve", !lost, player.isActive())
            if (back) returns(what)
            stops()
            drained(); live(3000); drained()
            assertFalse(case, player.busy)
            assertTrue(case, player.index == 0 && player.current != null)
            if (back && !lost) assertTrue("$case: solo fue un corte", Bench.sounding && player.isActive())
            else {
                assertEquals("$case: no suena, y menos por el parlante", heard, Bench.sounds.size)
                if (!back) assertEquals("$case: ni se abre el parlante", starts, androidStarts)
                assertTrue(case, !player.isActive() && player.message != null)
                if (!back) returns(what)
                live(2000)
                assertEquals("$case: al volver no suena sola", heard, Bench.sounds.size)
                player.play()
                until("$case: Reproducir") { Bench.sounding && Bench.track == 0 && player.isActive() }
            }
            closePlayer()
        }
    }

    @Test fun unpluggingTheExclusiveDacWhileTheEngineStops() = listOf(true, false).forEach { back ->
        stoppedAndAskedAgain { plugDac(); profile(VolumeMode.SOFTWARE, bar(-30.0)) }
        val heard = Bench.sounds.size
        unplugDac(); idle()
        assertFalse(player.isActive())
        if (back) plugDac("/dev/bus/usb/001/009")
        stops()
        drained(); live(3000); drained()
        assertEquals("no suena (volvió: $back)", heard, Bench.sounds.size)
        assertEquals("no salta al parlante", 0, androidStarts)
        assertFalse(player.isActive() || player.busy)
        if (!back) plugDac("/dev/bus/usb/001/009")
        player.play()
        until("Reproducir") { Bench.sounding && Bench.out == "usb" }
        assertNeverLouder(-30.0)
        closePlayer()
    }

    /** La música sonaba en el parlante, y se pidió ya con los audífonos puestos: cuenta la salida de cuando se tocó Reproducir. */
    @Test fun theOutputIsTheOneOfWhenItWasAsked() {
        cloud { shadowOf(am).setOutputDevices(listOf(speaker)) }
        Bench.stopping = CountDownLatch(1)
        player.stop(); settle()
        returns("cable")
        player.play(); settle()
        val heard = Bench.sounds.size
        becomingNoisy(); leaves("cable"); returns("cable")
        assertFalse(player.isActive())
        stops()
        drained(); live(2000); drained()
        assertEquals(heard, Bench.sounds.size)
        player.play()
        until("Reproducir") { Bench.sounding }
    }

    /** Lo que se pida después manda, y no se abre nada de más. */
    @Test fun ordersWhileTheEngineStops() = listOf("nada más", "Pausa", "Detener", "Reproducir otra vez", "otra canción", "otra canción antes", "llamada").forEach { then ->
        cloud()
        Bench.stopping = CountDownLatch(1)
        val opens = { Bench.calls.count { it == "openFile" } }
        val before = opens()
        player.stop(); settle()
        if (then == "otra canción antes") player.playIndex(3)
        player.play(); settle()
        when (then) {
            "Pausa" -> player.togglePause()
            "Detener" -> player.stop()
            "Reproducir otra vez" -> player.play()
            "otra canción" -> player.playIndex(3)
            "llamada" -> { focusAnswer(false); focusChange(AudioManager.AUDIOFOCUS_LOSS_TRANSIENT) }
        }
        settle()
        assertEquals(then, then !in listOf("Pausa", "Detener", "llamada"), player.isActive())
        stops()
        drained(); live(1000); drained()
        assertFalse(then, player.busy)
        when (then) {
            "Pausa" -> { assertFalse(Bench.sounding || player.isActive()); player.play() }
            "Detener" -> {
                assertFalse(Bench.sounding || player.isActive() || player.playing || player.suspended)
                assertEquals("no se abre para detenerla", before, opens())
                assertFalse("sin foco", Bench.focus)
                player.play()
            }
            "llamada" -> { assertFalse(Bench.sounding); focusAnswer(true); focusChange(AudioManager.AUDIOFOCUS_GAIN) }
        }
        until("$then: suena") { Bench.sounding && player.isActive() }
        drained()
        assertEquals(then, if (then.startsWith("otra canción")) 3 else 0, Bench.track)
        assertEquals(then, Bench.track, player.index)
        if (then != "otra canción") assertEquals("$then: se abre una vez", before + 1, opens())
        closePlayer()
    }

    /** Detener, una canción desde los 30 s y Reproducir: ya estaba pedida, así que no la empieza otra vez desde el principio. */
    @Test fun playAfterStopAndAChoiceDoesNotRestartIt() {
        cloud()
        Bench.stopping = CountDownLatch(1)
        player.stop(); settle()
        player.playIndex(3, 30.0)
        player.pause(); player.play(); settle()
        assertTrue(player.isActive())
        stops()
        until("la 3") { Bench.sounding && player.index == 3 && !player.busy }
        drained(); live(1000); drained()
        assertTrue(Bench.sounding && player.isActive())
        assertEquals(listOf("seek 30.0"), Bench.calls.filter { it.startsWith("seek") })
        assertFalse("una sola vez", "jump" in Bench.calls)
    }

    /** Una canción que no abre cierra la salida en su turno; si la que se pidió después ya suena, no la toca. */
    @Test fun aLateCloseDoesNotStopTheOneThatFollows() {
        cloud()
        hold = CountDownLatch(1)
        fault = { if (it == 2) IOException("sin red") else null }
        player.playIndex(2, 30.0)
        until("pidiéndola") { fetched.count { it == 2 } == 1 }
        player.playIndex(3, 30.0); settle()   // ya espera su turno cuando la 2 falla
        arrives()
        until("la 3") { Bench.sounding && player.index == 3 && !player.busy }
        drained(); live(2000); drained()
        assertTrue("sigue sonando", Bench.sounding && player.isActive() && Bench.track == 3)
    }

    /** Lo que suena en el DAC en exclusivo no tiene que ver con unos audífonos que se apagan. */
    @Test fun headphonesThatWereNotPlayingDoNotMatter() {
        chosen { onAndroid("Bluetooth")(); plugDac(); profile(VolumeMode.SOFTWARE, bar(-30.0)) }
        assertEquals("usb", Bench.out)
        becomingNoisy()
        leaves("Bluetooth")
        assertTrue(Bench.sounding && player.isActive())
        arrives()
        until("la elegida") { Bench.sounding && Bench.track == 2 }
    }

    /** Pausa, Reproducir, Siguiente, Detener y tocar una canción, en cualquier orden, con la nube lenta. Manda la última. */
    @Test fun quickOrdersInAnyOrder() = (1..40).forEach { seed ->
        val r = java.util.Random(seed.toLong())
        cloud()
        val done = mutableListOf<String>()
        var want = true
        var song = -1
        val silent = { why: String -> settle(); assertFalse("$why · semilla $seed: $done", Bench.sounding) }
        repeat(14) {
            if (hold == null && r.nextInt(3) == 0) { done += "nube lenta"; hold = CountDownLatch(1) }
            when (r.nextInt(8)) {
                0, 1 -> { done += "pausa"; player.pause(); want = false; silent("Pausa calla") }
                2, 3 -> { done += "play"; player.play(); want = true }
                4 -> { done += "siguiente"; if (player.hasNext) { player.next(); want = true; song = -1 } }
                5 -> { done += "detener"; player.stop(); want = false; song = -1; silent("Detener calla") }
                6 -> { song = r.nextInt(4); done += "canción $song"; player.playIndex(song, if (r.nextBoolean()) 0.0 else 30.0); want = true }
                else -> { done += "llega"; hold?.countDown(); hold = null }
            }
            repeat(r.nextInt(4)) { idle(); Thread.sleep(1) }
            if (!want) silent("callada")
        }
        hold?.countDown(); hold = null
        drained(); live(1000); drained()
        assertEquals("busy · semilla $seed: $done", false, player.busy)
        assertEquals("suena · semilla $seed: $done", want, Bench.sounding)
        assertEquals("activa · semilla $seed: $done", want, player.isActive())
        if (want) assertEquals("pantalla · semilla $seed: $done", player.index, Bench.track)
        if (want && song >= 0) assertEquals("la elegida · semilla $seed: $done", song, player.index)
        closePlayer()
    }
}
