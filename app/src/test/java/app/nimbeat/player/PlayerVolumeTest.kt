package app.nimbeat.player

import android.media.AudioDeviceInfo
import android.net.Uri
import android.os.ParcelFileDescriptor
import app.nimbeat.R
import app.nimbeat.player.Player.VolumeMode
import app.nimbeat.player.PlayerStartTest.Bench
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.AudioDeviceInfoBuilder
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/** D-340: nadie se queda sin oídos. El DAC de mentira está a 0 dB mientras nadie le pida otra cosa. */
class PlayerVolumeTest : PlayerRig() {
    private fun start(mode: VolumeMode, db: Double, hardware: Boolean = true) {
        Bench.hardware = hardware
        plugDac()
        profile(mode, if (db <= -Player.RANGE_DB) 0f else bar(db))
        playing()
    }
    private val dacDb get() = Bench.db ?: Bench.ownDb
    private val total get() = 20 * Math.log10(Bench.level)

    // ------------------------------------------------------------ DSD

    /** Se elige Software mientras se abre un DSD que iba tal cual: sin esto salía a todo lo que da el DAC. */
    @Test fun softwareChosenWhileADsdIsOpening() = listOf(true, false).forEach { hardware ->
        Bench.reset()
        focusAnswer(true)
        Bench.dsd = true
        Bench.hardware = hardware
        val preparing = CountDownLatch(1)
        Bench.preparing = preparing
        plugDac()
        profile(VolumeMode.AUTO, bar(-40.0))
        open()
        until("preparándose") { Bench.calls.any { it.startsWith("prepareUsb") } }
        player.selectVolumeMode(VolumeMode.SOFTWARE)
        settle()
        preparing.countDown()
        until("música") { Bench.sounding }
        assertNeverLouder(-40.0)
        assertTrue("convertido a PCM", Bench.toPcm)
        assertEquals(-40.0, total, 0.1)
        assertNull(player.loudAsk)
        closePlayer()
    }

    /** Entre dos canciones de distinto formato, lo mismo. */
    @Test fun softwareChosenBetweenTwoDsd() {
        Bench.dsd = true
        Bench.gapless = false
        start(VolumeMode.AUTO, -40.0)
        until("la siguiente") { Bench.next == 1 }
        val advancing = CountDownLatch(1)
        Bench.advancing = advancing
        Bench.usbEnded = true
        until("cambiando de canción") { player.busy }
        player.selectVolumeMode(VolumeMode.SOFTWARE)
        advancing.countDown()
        until("la segunda") { player.index == 1 && Bench.sounding }
        assertNeverLouder(-40.0)
        assertTrue(Bench.toPcm)
        assertEquals(-40.0, total, 0.1)
    }

    /** Y mientras suena: baja el motor, se reabre convertido y el DAC vuelve a 0 dB, sin sumarse ni pasarse. */
    @Test fun softwareWhileADsdSounds() {
        Bench.dsd = true
        start(VolumeMode.AUTO, -30.0)
        player.selectVolumeMode(VolumeMode.SOFTWARE)
        until("convertido") { Bench.toPcm && Bench.sounding }
        drained()
        assertEquals(-30.0, total, 0.1)
        assertEquals(0.0, dacDb, 1e-3)
        player.selectVolumeMode(VolumeMode.AUTO)
        until("tal cual") { !Bench.toPcm && Bench.sounding }
        assertEquals(-30.0, dacDb, 1e-3)
        assertNeverLouder(-30.0)
    }

    // ------------------------------------------------------------ la barra en 0

    @Test fun zeroIsSilenceWithTheVolumeInTheDac() = listOf(false, true).forEach { dsd ->
        Bench.reset()
        focusAnswer(true)
        Bench.dsd = dsd
        start(VolumeMode.AUTO, -30.0)
        var from = Bench.calls.size
        player.setVolume(0f)
        until("la orden") { dacDb == -200.0 }
        val down = Bench.calls.toList().drop(from)
        assertTrue("$down", down.indexOf("setMuted true") in 0 until down.indexOfFirst { it.startsWith("usbSetVolume") })
        assertTrue(Bench.muted && !player.paused)
        // Al subir: la orden, la respuesta y recién ahí la música.
        from = Bench.calls.size
        val slow = CountDownLatch(1).also { Bench.wait = it }
        player.setVolume(bar(-40.0))
        until("la orden") { Bench.calls.drop(from).any { it.startsWith("usbSetVolume") } }
        settle()
        assertTrue("todavía callada", Bench.muted)
        slow.countDown()
        until("vuelve") { !Bench.muted }
        assertEquals(-40.0, dacDb, 1e-3)
        assertNeverLouder(-30.0)
        closePlayer()
    }

    @Test fun startingAtZeroIsSilentAndTheMuteDoesNotStay() {
        start(VolumeMode.AUTO, -60.0)
        assertTrue(Bench.muted)
        assertEquals(0.0, Bench.level, 0.0)
        // Al pasar a Software manda la ganancia: también en 0, y al subir la barra se oye.
        player.selectVolumeMode(VolumeMode.SOFTWARE)
        drained()
        assertFalse(Bench.muted)
        assertEquals(0.0, Bench.gain, 0.0)
        player.setVolume(bar(-50.0))
        until("el DAC a 0 dB") { pass(50); dacDb == 0.0 }
        assertEquals(-50.0, total, 0.1)
        // Y a una salida de Android nunca llega callada.
        player.selectVolumeMode(VolumeMode.AUTO)
        player.setVolume(0f)
        until("callada") { Bench.muted }
        player.stop()
        until("detenida") { !player.playing }
        unplugDac()
        settle()
        player.play()
        until("por el teléfono") { Bench.out == "android" && Bench.sounding }
        assertFalse(Bench.muted)
        assertEquals(0.0, total, 1e-6)
    }

    // ------------------------------------------------------------ Solo el DAC, sin volumen por USB

    @Test fun onlyTheDacWithoutUsbVolumeAsksFirst() {
        Bench.hardware = false
        plugDac()
        profile(VolumeMode.DAC, bar(-40.0))
        open()
        until("abierta") { player.playing && !player.busy }
        settle()
        assertTrue(player.paused && !Bench.sounding)
        assertEquals(text(R.string.pl_loud_dac), player.message)
        assertEquals(VolumeMode.AUTO, player.loudAsk)
        player.play()   // Reproducir no es la confirmación
        settle()
        assertTrue(player.paused && !Bench.sounding)
        assertEquals(text(R.string.pl_loud_dac), player.message)
        // Automático: el volumen lo lleva Nimbeat, al nivel de la barra.
        player.playSofter()
        until("música") { Bench.sounding }
        assertEquals(VolumeMode.AUTO, player.volumeMode)
        assertEquals(-40.0, total, 0.1)
        assertNull(player.message)
        assertNull(player.loudAsk)
        assertNeverLouder(-40.0)
        // De vuelta a Solo el DAC mientras suena: se calla antes de subir.
        player.selectVolumeMode(VolumeMode.DAC)
        settle()
        assertTrue(player.paused && !Bench.sounding)
        assertNeverLouder(-40.0)
        // Confirmado, suena al máximo, también en la canción siguiente.
        player.playLoud()
        until("música") { Bench.sounding }
        assertEquals(0.0, total, 1e-6)
        assertNull(player.message)
        Bench.gapless = false
        player.playIndex(2)
        until("otra") { player.index == 2 && Bench.sounding && !player.busy }
        // Al reconectar el DAC se vuelve a preguntar.
        unplugDac()
        until("sin DAC") { !player.playing }
        drained()
        plugDac("/dev/bus/usb/001/009")
        player.play()
        until("abierta") { player.playing && !player.busy }
        settle()
        assertTrue(player.paused && player.loudAsk != null)
    }

    @Test fun atTheTopThereIsNothingToAsk() {
        start(VolumeMode.DAC, 0.0, hardware = false)
        assertNull(player.loudAsk)
        assertEquals(0.0, total, 1e-6)
    }

    /** En Automático, un DSD sin convertir en un DAC sin volumen por USB también iría a tope: se ofrece Software. */
    @Test fun aDsdInAutomaticAsksToo() {
        Bench.dsd = true
        Bench.hardware = false
        plugDac()
        profile(VolumeMode.AUTO, bar(-40.0))
        open()
        until("abierta") { player.playing && !player.busy }
        settle()
        assertTrue(player.paused && !Bench.sounding)
        assertEquals(text(R.string.pl_loud_dsd), player.message)
        assertEquals(VolumeMode.SOFTWARE, player.loudAsk)
        player.playSofter()
        until("música") { Bench.sounding && !player.paused }
        assertTrue(Bench.toPcm)
        assertEquals(-40.0, total, 0.1)
        assertNeverLouder(-40.0)
    }

    // ------------------------------------------------------------ la confirmación y la barra

    /** Un DSD que va sin convertir a un DAC sin volumen por USB, confirmado con la barra en [bar]. */
    private fun confirmed(bar: Float = 0.8f) {
        Bench.reset()
        focusAnswer(true)
        Bench.dsd = true
        Bench.hardware = false
        Bench.gapless = false
        plugDac()
        profile(VolumeMode.AUTO, bar)
        open()
        until("pregunta") { player.loudAsk != null }
        player.playLoud()
        until("suena") { Bench.sounding }
        assertEquals("confirmado, al máximo", 1.0, Bench.level, 1e-6)
    }
    private fun song(i: Int, dsd: Boolean) {
        Bench.dsd = dsd
        player.playIndex(i)
        until("la canción $i") { player.index == i && player.playing && !player.busy }
        settle()
    }
    /** La canción quedó en pausa preguntando, y no salió nada a tope. */
    private fun asksAgain(why: String) {
        settle()
        assertTrue(why, player.paused && !Bench.sounding && player.loudAsk == VolumeMode.SOFTWARE)
        assertEquals(text(R.string.pl_loud_dsd), player.message)
    }

    /** Se confirmó con la barra a 80 %; con ella en 0 la siguiente canción calla, no suena a 0 dB. */
    @Test fun zeroIsSilenceAlsoAfterConfirmingTheTop() {
        confirmed()
        song(1, dsd = false)
        player.setVolume(0f)
        player.commitVolume()
        settle()
        assertEquals(0.0, Bench.level, 0.0)
        val from = Bench.loudness.size
        song(2, dsd = true)
        live(1000)
        assertTrue("suena, callada, y sin preguntar", player.playing && !player.paused && player.loudAsk == null)
        assertEquals(0.0, Bench.level, 0.0)
        assertTrue("${Bench.loudness.drop(from)}", Bench.loudness.toList().drop(from).all { it.second == 0.0 })
        assertEquals(text(R.string.pl_vol_fixed_zero), player.volumeText())
        // Subirla no suelta el máximo: pregunta. Los botones del teléfono también la suben.
        assertTrue(player.onVolumeKey(false))
        assertEquals(0f, player.exclusiveVolume)
        assertTrue(player.onVolumeKey(true))
        asksAgain("al subir desde 0")
        assertEquals(1, player.volumeSteps())
        player.onVolumeKey(true)
        asksAgain("otra pulsación no tapa la pregunta")
        assertTrue("${Bench.loudness.drop(from)}", Bench.loudness.toList().drop(from).all { it.second == 0.0 })
        player.playSofter()
        until("convertida") { Bench.toPcm && Bench.sounding }
        assertEquals(Player.gainOf(player.exclusiveVolume), Bench.level, 1e-6)
    }

    /** Con el DSD sonando al máximo, la barra a 0 calla en el acto; de vuelta arriba, pregunta. */
    @Test fun movingToZeroWhileItSoundsAtTheTopSilencesIt() {
        confirmed()
        player.setVolume(0f)
        assertEquals("en el acto", 0.0, Bench.level, 0.0)
        settle()
        assertTrue(player.playing && !player.paused)
        player.pause()
        player.play()
        until("sigue") { !player.paused && !Bench.paused }
        assertEquals("tras pausar y seguir", 0.0, Bench.level, 0.0)
        val from = Bench.loudness.size
        player.setVolume(0.9f)
        asksAgain("aunque suba más que antes")
        assertTrue(Bench.loudness.toList().drop(from).all { it.second == 0.0 })
        // De nuevo a 0 ya no hay nada que preguntar, y no suena sola.
        player.setVolume(0f)
        settle()
        assertTrue(player.loudAsk == null && player.message == null && player.paused)
        player.setVolume(0.9f)
        asksAgain("otra vez")
        player.playLoud()
        until("confirmado") { Bench.sounding }
        assertEquals(1.0, Bench.level, 1e-6)
    }

    /** La confirmación es para la barra con que se dio: más abajo se vuelve a preguntar; más arriba, no. */
    @Test fun theConfirmationIsForThatBar() {
        confirmed()
        song(1, dsd = false)
        player.setVolume(0.9f)
        song(2, dsd = true)
        assertTrue("subirla no pregunta", Bench.sounding && player.loudAsk == null)
        song(1, dsd = false)
        player.setVolume(0.1f)
        settle()
        val from = Bench.loudness.size
        song(2, dsd = true)
        asksAgain("con la barra más abajo")
        assertNeverLouder(Player.dbOf(0.1f), since = from)
        // Bajó de lo confirmado: volver a subirla no revive el permiso.
        confirmed()
        song(1, dsd = false)
        player.setVolume(0.1f)
        player.setVolume(0.8f)
        song(2, dsd = true)
        asksAgain("bajó y volvió")
        // Y bajarla mientras suena a tope pregunta en el acto.
        player.playLoud()
        until("suena") { Bench.sounding }
        player.setVolume(0.5f)
        asksAgain("al bajarla sonando")
        player.setVolume(1f)
        settle()
        assertTrue("al 100 % no hay nada que preguntar", player.loudAsk == null && player.message == null)
        player.play()
        until("suena") { Bench.sounding }
        assertEquals(1.0, Bench.level, 1e-6)
    }

    /** La barra se baja mientras llega otra canción: la que sonaba al máximo calla, y no se pregunta por ella sino por la que llega. */
    @Test fun loweringTheBarWhileTheNextOneArrives() = listOf(false, true).forEach { dsd ->
        confirmed()
        val slow = CountDownLatch(1)
        player.openRemote = { slow.await(30, TimeUnit.SECONDS); ParcelFileDescriptor.open(File(tracks[1].uri.path!!), ParcelFileDescriptor.MODE_READ_ONLY) }
        player.queue[1] = Player.Track(Uri.parse("nube://1/1"), "Nube 1", "")
        player.playIndex(1, 30.0)
        until("abriéndola") { player.busy && !player.playing }
        settle()
        assertEquals("todavía suena la confirmada", 1.0, Bench.level, 1e-6)
        val from = Bench.loudness.size
        player.setVolume(0.5f)
        assertEquals("calla", 0.0, Bench.level, 0.0)
        settle()
        assertTrue("sin preguntar", player.loudAsk == null && player.message == null && player.isActive())
        Bench.dsd = dsd
        slow.countDown()
        until("llegó") { player.index == 1 && player.playing && !player.busy }
        if (dsd) asksAgain("la que llega también es fija")
        else { until("suena") { Bench.sounding }; assertEquals(Player.gainOf(0.5f), Bench.level, 1e-6) }
        assertNeverLouder(Player.dbOf(0.5f), since = from)
        closePlayer()
    }

    /** Una pregunta sin contestar se va con su canción. */
    @Test fun anotherSongTakesTheQuestionAway() {
        Bench.dsd = true
        Bench.hardware = false
        Bench.gapless = false
        plugDac()
        profile(VolumeMode.AUTO, 0.5f)
        open()
        until("pregunta") { player.loudAsk != null }
        val preparing = CountDownLatch(1).also { Bench.preparing = it }
        Bench.dsd = false
        player.playIndex(1)
        until("abriéndola") { player.busy && player.index == 1 }
        assertNull(player.loudAsk)
        preparing.countDown()
        until("suena") { Bench.sounding }
        assertEquals(Player.gainOf(0.5f), Bench.level, 1e-6)
    }

    /** «Solo el DAC» sin volumen por USB: desde Software en 0 no sale un golpe al máximo. */
    @Test fun fromSoftwareAtZeroToAFixedVolumeStaysSilent() {
        start(VolumeMode.SOFTWARE, -60.0, hardware = false)
        assertEquals(0.0, Bench.level, 0.0)
        player.selectVolumeMode(VolumeMode.DAC)
        settle()
        assertTrue(Bench.sounding && player.loudAsk == null)
        assertTrue("${Bench.loudness}", Bench.loudness.all { it.second == 0.0 })
        player.selectVolumeMode(VolumeMode.SOFTWARE)
        settle()
        assertTrue("${Bench.loudness}", Bench.loudness.all { it.second == 0.0 })
        player.setVolume(bar(-30.0))
        settle()
        assertEquals(-30.0, total, 0.1)
    }

    /** Fuera del exclusivo la barra de Nimbeat no manda: ni calla ni pregunta. */
    @Test fun androidOutputsNeitherAskNorGoSilent() = listOf(Player.Output.SHARED, Player.Output.SYSTEM).forEach { output ->
        Bench.reset()
        focusAnswer(true)
        Bench.hardware = false
        plugDac()
        shadowOf(am).setOutputDevices(listOf(AudioDeviceInfoBuilder.newBuilder().setType(AudioDeviceInfo.TYPE_USB_DEVICE).build()))
        profile(VolumeMode.DAC, 0f, output)
        playing()
        assertTrue(Bench.out == "android" && player.loudAsk == null && !Bench.muted)
        assertEquals(1.0, Bench.level, 1e-6)
        closePlayer()
    }

    // ------------------------------------------------------------ cambiar quién lleva el volumen

    @Test fun changingWhoHoldsTheVolumeKeepsTheLevel() {
        start(VolumeMode.AUTO, -30.0)
        repeat(3) {
            player.selectVolumeMode(VolumeMode.SOFTWARE)
            settle()                                             // sin que pase el tiempo, el DAC sigue bajo
            assertEquals(-30.0, dacDb, 1e-3)
            until("el DAC a 0 dB") { dacDb == 0.0 }
            assertEquals(-30.0, total, 0.1)
            player.selectVolumeMode(VolumeMode.DAC)
            until("en el DAC") { dacDb < -29.9 && Bench.gain == 1.0 }
            assertEquals(-30.0, total, 0.1)
        }
        assertEquals(1, Bench.sounds.size)   // sin cortes
        assertNeverLouder(-30.0)
    }

    /** El DAC quedó bajo en una sesión anterior de la app: en Software no se suman las dos bajadas. */
    @Test fun aDacLeftLowIsLiftedInSilenceNextTime() {
        start(VolumeMode.AUTO, -30.0)
        player.stop()
        until("detenida") { !player.playing }
        closePlayer()
        Bench.reset()
        focusAnswer(true)
        Bench.ownDb = -30.0
        start(VolumeMode.SOFTWARE, -20.0)
        assertEquals(-20.0, total, 0.1)
        assertEquals(0.0, dacDb, 1e-3)
        assertTrue(Bench.sounds.single().db == 0.0)   // antes de la primera nota
        assertNeverLouder(-20.0)
    }

    /** Un DAC al que Nimbeat nunca le bajó el volumen se queda como está. */
    @Test fun aDacNeverTouchedIsLeftAlone() {
        Bench.ownDb = -12.0
        start(VolumeMode.SOFTWARE, -20.0)
        drained()
        assertEquals(0, Bench.orders)
    }

    /** Barra y modos al azar: nunca más fuerte que lo pedido, y al final, justo lo pedido. */
    @Test fun randomChangesNeverGetLouder() = (1..20).forEach { seed ->
        Bench.reset()
        focusAnswer(true)
        val r = java.util.Random(seed.toLong())
        Bench.dsd = seed % 3 == 0
        val modes = listOf(VolumeMode.AUTO, VolumeMode.SOFTWARE, VolumeMode.DAC)
        start(VolumeMode.AUTO, -20.0)
        var top = -20.0
        val done = mutableListOf<String>()
        repeat(30) {
            when (r.nextInt(6)) {
                0, 1 -> modes[r.nextInt(3)].let { done += it.name; player.selectVolumeMode(it) }
                2, 3 -> { val v = r.nextInt(21) / 30f; done += "barra $v"; top = maxOf(top, Player.dbOf(v)); player.setVolume(v) }
                4 -> { done += "DAC"; Bench.wait = Bench.wait?.let { it.countDown(); null } ?: CountDownLatch(1) }
                5 -> { done += "tiempo"; pass(60) }
            }
            repeat(r.nextInt(3)) { idle(); Thread.sleep(1) }
        }
        Bench.wait?.countDown(); Bench.wait = null
        player.setVolume(bar(-25.0))
        val want = gain(-25.0)
        until("a −25 dB · semilla $seed: $done") { Math.abs(Bench.level - want) < want * 0.01 }
        val worst = Bench.loudness.toList().maxByOrNull { it.second }!!
        assertTrue("$worst · semilla $seed: $done", worst.second <= gain(top) * 1.001)
        closePlayer()
    }
}
