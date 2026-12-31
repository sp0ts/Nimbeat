package app.nimbeat.player

import android.media.AudioDeviceInfo
import android.media.AudioManager
import app.nimbeat.R
import app.nimbeat.library.Playable
import app.nimbeat.player.Player.VolumeMode
import app.nimbeat.player.PlayerStartTest.Bench
import kotlinx.coroutines.CompletableDeferred
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.AudioDeviceInfoBuilder
import org.robolectric.util.ReflectionHelpers

/** D-343: una salida que se pierde no pierde el punto, no salta a otra y no vuelve a sonar sola. */
class PlayerResumeTest : PlayerRig() {
    /** Con canciones de la biblioteca, para que la sesión se guarde. */
    private val library = songs(3).mapIndexed { i, t -> t.copy(info = Playable(i + 1L, t.uri.toString(), t.name, "", "", null, 200_000, "")) }

    private fun device(type: Int, id: Int, name: String = "") = AudioDeviceInfoBuilder.newBuilder().setType(type).build().also {
        val port: Any = ReflectionHelpers.getField(it, "mPort")
        val base = Class.forName("android.media.AudioPort")
        fun set(field: String, value: Any) = base.getDeclaredField(field).apply { isAccessible = true }.set(port, value)
        set("mName", name)
        set("mHandle", Class.forName("android.media.AudioHandle").getDeclaredConstructor(Int::class.java).apply { isAccessible = true }.newInstance(id))
    }
    private val speaker by lazy { device(AudioDeviceInfo.TYPE_BUILTIN_SPEAKER, 2) }
    private val headphones by lazy { device(AudioDeviceInfo.TYPE_BLUETOOTH_A2DP, 7, "WH-1000XM4") }
    private fun outputs(vararg d: AudioDeviceInfo) = shadowOf(am).setOutputDevices(d.toList())

    private fun dac(mode: VolumeMode = VolumeMode.AUTO, db: Double = -30.0) {
        plugDac()
        profile(mode, bar(db))
        playing(library)
    }
    private fun at(seconds: Double) {
        Bench.position = seconds
        until("en $seconds") { player.positionSeconds() == seconds }
    }
    private fun assertParked(song: Int, seconds: Double) {
        until("en pausa ahí") { player.suspended && !player.busy }
        drained()
        assertFalse(player.playing || Bench.sounding || player.isActive())
        assertEquals(song, player.index)
        assertEquals(seconds, player.positionSeconds(), 1e-6)
        val (ids, i, saved) = player.savedSession()!!
        assertEquals(library.map { it.info!!.trackId }, ids)
        assertEquals(song, i)
        assertEquals(seconds, saved, 1e-6)
    }
    private val usbStarts get() = Bench.calls.count { it == "usbStart" }
    private val androidStarts get() = Bench.calls.count { it == "androidStart" }
    private fun usbDies(stage: String = "envío", code: Int = 19, error: String = "No such device") {
        Bench.usbExtra = ",\"error\":\"$error\",\"stage\":\"$stage\",\"code\":$code"
    }

    // ------------------------------------------------------------ el DAC

    /** El aviso del cable, el error del motor o los dos, en cualquier orden. */
    @Test fun unpluggingTheDacKeepsThePoint() {
        val ways = listOf<Pair<String, () -> Unit>>(
            "solo el cable" to { unplugDac() },
            "solo el motor" to { unplugDac(tell = false); usbDies() },
            "el motor y después el cable" to { val d = Bench.dac!!; unplugDac(tell = false); usbDies(); until("parada") { !player.playing }; tellDetached(d) },
            "el motor antes de que el DAC salga de la lista" to { val d = Bench.dac!!; usbDies(); until("parada") { !player.playing }; Bench.usbFails = "{\"error\":\"No such device\",\"code\":19}"; live(1500); Bench.dac = null; tellDetached(d) },
            "los dos juntos" to { usbDies(); unplugDac() },
            "el cable, con el motor quejándose después" to { unplugDac(); usbDies() },
        )
        for ((what, lose) in ways) {
            Bench.reset(); focusAnswer(true)
            dac()
            Bench.track = 1   // ya encadenó la segunda y la pantalla todavía no lo sabe
            at(83.5)
            lose()
            assertParked(1, 83.5)
            assertTrue(what, player.message in listOf(text(R.string.pl_dac_disconnected), text(R.string.pl_dac_gone)))
            assertEquals("$what: no salta al altavoz", 0, androidStarts)
            // Al reconectar no suena sola, y Reproducir sigue desde ahí, al volumen de la barra.
            Bench.usbExtra = ""; Bench.usbFails = null
            plugDac("/dev/bus/usb/001/007")
            live(2000)
            assertFalse(what, player.playing || Bench.sounding)
            Bench.position = 83.5
            val heard = Bench.sounds.size
            player.play()
            until("$what: sigue") { Bench.sounding }
            assertEquals(1, player.index)
            assertTrue("$what: ${Bench.calls}", Bench.calls.contains("seek 83.5"))
            assertEquals(what, -30.0, Bench.sounds[heard].db!!, 1e-3)
            assertTrue(what, Bench.sounds[heard].focus)
            assertNeverLouder(-30.0)
            closePlayer()
        }
    }

    @Test fun pausedOrDsdIsTheSame() {
        Bench.dsd = true
        dac()
        at(40.0)
        player.pause()
        unplugDac()
        assertParked(0, 40.0)
    }

    /** Apenas quedó en pausa ya no hay nada de esa salida ni se retiene el sonido del teléfono. */
    @Test fun aLostOutputGivesTheFocusBack() {
        dac()
        assertTrue(Bench.focus)
        unplugDac()
        assertParked(0, 1.0)
        assertFalse(Bench.focus)
    }

    @Test fun aPassingUsbErrorReopensOnceAtTheSamePoint() {
        dac()
        at(50.0)
        val heard = Bench.sounds.size
        usbDies("espera", 110, "Connection timed out")
        until("parada") { !player.playing }
        Bench.usbExtra = ""
        assertTrue("se ve cargando, no detenida", player.busy && player.isActive())
        until("vuelve") { Bench.sounding && player.playing }
        assertEquals(2, usbStarts)
        assertTrue(Bench.calls.contains("seek 50.0"))
        assertEquals(-30.0, Bench.sounds[heard].db!!, 1e-3)
        assertNull(player.message)
        assertNeverLouder(-30.0)
        // Vuelve a fallar enseguida: en pausa ahí, con el aviso.
        at(55.0)
        usbDies("espera", 110, "Connection timed out")
        assertParked(0, 55.0)
        assertEquals(2, usbStarts)
        assertEquals(text(R.string.pl_usb_out_died, "Connection timed out"), player.message)
        // Mucho después, otro tropiezo tiene su intento.
        Bench.usbExtra = ""
        player.play()
        until("sigue") { Bench.sounding }
        live(Comeback.CALM_MS + 1000)
        usbDies("espera", 110, "Connection timed out")
        until("parada") { !player.playing }
        Bench.usbExtra = ""
        until("vuelve") { Bench.sounding }
    }

    @Test fun pauseWhileItComesBackStays() {
        dac()
        at(50.0)
        usbDies("espera", 110, "Connection timed out")
        until("parada") { !player.playing }
        Bench.usbExtra = ""
        player.pause()
        assertParked(0, 50.0)
        assertEquals(1, usbStarts)
    }

    @Test fun stopWhileItComesBackStays() {
        dac()
        usbDies("espera", 110, "Connection timed out")
        until("parada") { !player.playing }
        Bench.usbExtra = ""
        player.stop()
        live(3000)
        drained()
        assertFalse(player.playing || player.suspended || player.busy || Bench.sounding)
        assertEquals(1, usbStarts)
    }

    // ------------------------------------------------------------ el permiso USB

    @Test fun aDeniedOrSlowPermissionKeepsThePoint() {
        dac()
        at(83.5)
        unplugDac()
        assertParked(0, 83.5)
        plugDac("/dev/bus/usb/001/008")
        // Negado.
        var asked = CompletableDeferred<Boolean>().also { Bench.permission = it }
        player.play()
        settle()
        assertEquals("mientras se pregunta", 83.5, player.positionSeconds(), 1e-6)
        player.saveSession()
        assertEquals(83.5, player.savedSession()!!.third, 1e-6)
        asked.complete(false)
        assertParked(0, 83.5)
        assertEquals(text(R.string.pl_no_dac_perm), player.message)
        // Sin respuesta.
        asked = CompletableDeferred<Boolean>().also { Bench.permission = it }
        player.play()
        live(Player.PERMISSION_WAIT_MS - 5000)
        assertTrue("todavía espera", player.busy)
        live(6000)
        assertFalse("ya no espera", player.busy)
        assertParked(0, 83.5)
        // Detener mientras se pregunta no espera la respuesta.
        player.play()
        settle()
        player.stop()
        until("detenida") { !player.busy && !player.suspended }
        assertNull("Detener no es un permiso negado", player.message)
        assertFalse(player.playing)
        // Dado: sigue. (Detener sí vuelve al principio.)
        Bench.permission = null
        player.play()
        until("música") { Bench.sounding }
    }

    // ------------------------------------------------------------ Bluetooth, cable y altavoz

    private fun androidDies(gone: Boolean = true) {
        Bench.android = """{"running":false,"finished":false,"disconnected":$gone,"died":true,"stage":"callback","code":-899,"error":"AAUDIO_ERROR_DISCONNECTED"}"""
    }
    private fun revive() { Bench.android = "" }

    @Test fun headphonesTurnedOffPauseThereAndNeverUseTheSpeaker() {
        val ways = listOf<Pair<String, () -> Unit>>(
            "ruidoso, lista y motor" to { becomingNoisy(); idle(); outputs(speaker); androidDies() },
            "el motor primero, con la lista vieja" to { androidDies(); until("parada") { !player.playing }; becomingNoisy(); live(500); outputs(speaker) },
            "sin el aviso de ruidoso" to { androidDies(); until("parada") { !player.playing }; outputs(speaker) },
            "Android avisa, pero su lista no cambia" to { becomingNoisy(); idle(); androidDies(); until("parada") { !player.playing }; revive() },
            "todo junto" to { androidDies(); becomingNoisy(); outputs(speaker) },
        )
        for ((what, lose) in ways) for (pausesOnNoisy in listOf(true, false)) {
            Bench.reset(); focusAnswer(true)
            outputs(speaker, headphones)
            playing(library)
            player.changePauseOnDisconnect(pausesOnNoisy)
            assertTrue(player.localKey, player.localKey.startsWith("bt:"))
            at(120.25)
            lose()
            assertParked(0, 120.25)
            revive()
            live(5000)
            assertEquals("$what ($pausesOnNoisy)", 1, androidStarts)
            closePlayer()
        }
    }

    /** Cambió el códec o Android reinició el audio: los audífonos siguen ahí. */
    @Test fun sameHeadphonesComeBackByThemselvesOnce() {
        outputs(speaker, headphones)
        Bench.androidOpened = """{"deviceId":7}"""
        playing(library)
        at(30.0)
        androidDies()
        until("parada") { !player.playing }
        revive()
        until("vuelve") { Bench.sounding && player.playing }
        assertEquals(2, androidStarts)
        assertTrue(Bench.calls.contains("seek 30.0"))
        at(33.0)
        androidDies()
        assertParked(0, 33.0)
        assertEquals(2, androidStarts)
        assertEquals(text(R.string.pl_android_out_gone), player.message)
    }

    /** Un DAC en Compartido suena por Android: para volver no hace falta el permiso USB. Y el punto se puede mover mientras vuelve. */
    @Test fun aSharedDacComesBackWithoutUsbPermission() {
        outputs(speaker, device(AudioDeviceInfo.TYPE_USB_DEVICE, 5, "DAC"))
        Bench.permission = CompletableDeferred()   // nadie contesta: no hay que preguntarlo
        Bench.androidOpened = """{"deviceId":5}"""
        plugDac()
        profile(VolumeMode.AUTO, bar(-30.0), Player.Output.SHARED)
        playing(library)
        assertEquals("android", Bench.out)
        at(30.0)
        androidDies()
        until("parada") { !player.playing }
        revive()
        player.seek(90.0)
        until("vuelve") { Bench.sounding && player.playing }
        assertTrue(Bench.calls.contains("seek 90.0"))
        assertEquals(2, androidStarts)
    }

    /** La lista todavía dice que están, pero Android abre el altavoz: no llega a sonar. */
    @Test fun reopeningOnAnotherDeviceDoesNotSound() {
        outputs(speaker, headphones)
        Bench.androidOpened = """{"deviceId":7}"""
        playing(library)
        at(30.0)
        val heard = Bench.sounds.size
        Bench.androidOpened = """{"deviceId":2}"""
        androidDies()
        until("parada") { !player.playing }
        revive()
        assertParked(0, 30.0)
        assertEquals(heard, Bench.sounds.size)
        assertEquals(2, androidStarts)
    }

    /** El caso del usuario: sonando por Bluetooth, conecta el DAC. Queda en pausa ahí y Reproducir sigue en el DAC. */
    @Test fun pluggingADacWhileOnBluetooth() {
        outputs(speaker, headphones)
        playing(library)
        at(61.0)
        profile(VolumeMode.AUTO, bar(-30.0))
        plugDac()
        androidDies()
        assertParked(0, 61.0)
        revive()
        assertEquals(0, usbStarts)
        player.play()
        until("en el DAC") { Bench.out == "usb" && Bench.sounding }
        assertTrue(Bench.calls.contains("seek 61.0"))
        assertEquals(-30.0, Bench.sounds.last().db!!, 1e-3)
    }

    @Test fun theQuadDacDoesNotJumpToTheSpeaker() {
        val wired = device(AudioDeviceInfo.TYPE_WIRED_HEADPHONES, 9)
        outputs(speaker, wired)
        player = Player(context)
        player.quadDacPhone = true
        player.setQueue(library)
        until("música") { Bench.sounding }
        assertEquals("direct", Bench.out)
        at(20.0)
        Bench.android = """{"direct":true,"running":false,"writeError":-32}"""
        outputs(speaker)
        assertParked(0, 20.0)
        assertEquals(0, androidStarts)
    }

    /** Durante una llamada Android corta la salida de los audífonos: al colgar sigue sola, si siguen ahí. */
    @Test fun aCallThatCutsTheOutputResumesAfterIt() = listOf(true, false).forEach { still ->
        Bench.reset(); focusAnswer(true)
        outputs(speaker, headphones)
        playing(library)
        at(15.0)
        focusChange(AudioManager.AUDIOFOCUS_LOSS_TRANSIENT)
        androidDies()
        until("en pausa") { player.suspended && !player.busy }
        revive()
        if (!still) outputs(speaker)
        focusChange(AudioManager.AUDIOFOCUS_GAIN)
        if (still) {
            until("sigue") { Bench.sounding }
            assertTrue(Bench.calls.contains("seek 15.0"))
        } else { live(2000); assertFalse(player.isActive()) }
        closePlayer()
    }

    // ------------------------------------------------------------ se pierde antes de abrirse

    /**
     * La salida se va mientras la canción todavía se abre, o la orden espera su turno: se pidió para el DAC (o los audífonos), y no
     * suena en el altavoz. Lo encontró el ensayo al azar.
     */
    @Test fun losingTheOutputWhileASongOpensDoesNotUseAnother() {
        val latch = { java.util.concurrent.CountDownLatch(1) }
        val ways = listOf<Pair<String, () -> Pair<java.util.concurrent.CountDownLatch, Int>>>(
            "la elegida espera su turno" to {
                val hold = latch().also { Bench.relinking = it }
                player.cycleRepeat(); settle()
                player.playIndex(2); unplugDac()
                hold to 2
            },
            "se está abriendo" to {
                val hold = latch().also { Bench.preparing = it }
                Bench.gapless = false
                player.playIndex(2)
                until("abriendo") { player.busy && player.index == 2 }
                unplugDac()
                hold to 2
            },
            "entre dos canciones de otro formato" to {
                Bench.gapless = false
                until("entregada") { Bench.next == 1 }
                val hold = latch().also { Bench.advancing = it }
                Bench.finishTrack()
                until("cambiando") { player.busy }
                unplugDac()
                hold to 1
            },
            "un ajuste que reabre la salida" to {
                val hold = latch().also { Bench.stopping = it }
                player.selectOutput(Player.Output.AUTO)
                until("cerrando") { player.busy }
                unplugDac()
                hold to 0
            },
        )
        for ((what, lose) in ways) {
            Bench.reset(); focusAnswer(true)
            outputs(speaker, headphones)
            dac()
            val (hold, song) = lose()
            settle()
            hold.countDown()
            until("$what: en pausa") { player.suspended && !player.busy }
            drained(); live(2000)
            assertFalse("$what: suena por ${Bench.out}", Bench.sounding || player.isActive())
            assertTrue("$what: ${Bench.sounds}", Bench.sounds.none { it.out == "android" })
            assertEquals(what, song, player.index)
            assertEquals(what, text(R.string.pl_dac_disconnected), player.message)
            // Pedirla otra vez sin el DAC sí es pedirla en el teléfono.
            Bench.preparing = null; Bench.advancing = null; Bench.stopping = null; Bench.relinking = null
            player.play()
            until("$what: en el teléfono") { Bench.sounding && Bench.out == "android" }
            assertEquals(what, song, player.index)
            closePlayer()
        }
    }

    /** Lo mismo con los audífonos: Android los quita mientras abre la salida. */
    @Test fun losingTheHeadphonesWhileASongOpensDoesNotUseTheSpeaker() {
        outputs(speaker, headphones)
        val hold = java.util.concurrent.CountDownLatch(1).also { Bench.preparing = it }
        open(library)
        until("preparando") { player.busy && player.index == 0 }
        outputs(speaker)
        hold.countDown()
        assertParked(0, 0.0)
        assertEquals(emptyList<PlayerStartTest.Sound>(), Bench.sounds.toList())
        assertEquals(text(R.string.pl_android_out_gone), player.message)
        player.play()
        until("ahora sí, por el altavoz") { Bench.sounding }
    }

    // ------------------------------------------------------------ todo junto, al azar

    /**
     * Cable, errores, audífonos, pausas, saltos y un DAC lento, en cualquier orden. Al empezar a sonar: nunca más fuerte que la barra,
     * con el foco, con la última orden en Reproducir y no en el teléfono si la música venía del DAC y nadie lo pidió. Al final, con
     * el DAC puesto, Reproducir siempre suena.
     */
    @Test fun randomLossesNeverBreakTheRules() = (1..16).forEach { seed ->
        Bench.reset(); focusAnswer(true)
        outputs(speaker, headphones)
        val r = java.util.Random(seed.toLong())
        val done = mutableListOf<String>()
        val bad = mutableListOf<String>()
        dac()
        player.cycleRepeat()
        var play = true
        var asked = true     // después de perder el DAC, la persona pidió música
        var forDac = true    // la música que suena o se está abriendo se pidió con el DAC como salida (la que se ve)
        Bench.onSound = { s ->
            val top = if (s.out == "usb") Player.gainOf(player.exclusiveVolume) else 1.0
            val level = if (Bench.muted) 0.0 else s.gain * (if (s.out == "usb") Math.pow(10.0, (s.db ?: 0.0) / 20) else 1.0)
            if (level > top * 1.001 || !s.focus || !play || s.out != "usb" && !asked) bad += "$s play=$play asked=$asked tras $done"
        }
        repeat(35) { n ->
            when (r.nextInt(14)) {
                0 -> if (Bench.dac != null) { done += "cable"; if (forDac) asked = false; val d = Bench.dac!!; Bench.dac = null; if (r.nextBoolean()) usbDies(); if (r.nextInt(4) > 0) tellDetached(d) else { usbDies(); } }
                1, 2 -> if (Bench.dac == null) { done += "DAC puesto"; Bench.usbExtra = ""; plugDac("/dev/bus/usb/001/1$n") }
                3 -> { done += "error USB"; usbDies("espera", 110, "Connection timed out") }
                4 -> { done += "sin error"; Bench.usbExtra = ""; Bench.android = "" }
                5 -> { done += "muere Android"; androidDies(r.nextBoolean()) }
                6 -> { done += "ruidoso"; becomingNoisy() }
                7 -> { done += "pausa"; play = false; player.pause() }
                8, 9 -> { done += "reproducir"; play = true; asked = true; val new = !player.isActive() && !player.playing; player.play(); if (new) forDac = player.localKey.startsWith("usb:") }
                10 -> { done += "detener"; play = false; player.stop() }
                11 -> { done += "canción"; play = true; asked = true; player.playIndex(r.nextInt(3)); forDac = player.localKey.startsWith("usb:") }
                12 -> { done += "DAC lento"; Bench.wait = Bench.wait?.let { it.countDown(); null } ?: java.util.concurrent.CountDownLatch(1) }
                13 -> { val v = r.nextInt(31) / 30f; done += "barra $v"; player.setVolume(v) }
            }
            if (r.nextInt(3) == 0) live(300L + r.nextInt(1500)) else repeat(r.nextInt(3)) { idle(); Thread.sleep(1) }
        }
        Bench.wait?.countDown(); Bench.wait = null; Bench.usbExtra = ""; Bench.android = ""
        if (Bench.dac == null) plugDac("/dev/bus/usb/001/200")
        drained(); live(2000); drained()
        if (!play) assertFalse("suena sin que nadie lo pida · semilla $seed: $done", Bench.sounding)
        play = true; asked = true
        player.setVolume(bar(-30.0))
        if (!Bench.sounding) player.play()
        until("música al final · semilla $seed: $done") { Bench.sounding && player.playing && !player.busy }
        assertEquals("semilla $seed", emptyList<String>(), bad)
        closePlayer()
    }

    // ------------------------------------------------------------ una canción que no abre

    @Test fun aRejectedSongShowsNothingOfThePreviousOneAndLetsGo() {
        dac()
        until("con ruta") { player.path != null }
        Bench.refusal = """{"error":"no","reason":"bits","rate":96000,"needBits":24,"hereBits":16,"offers":[{"bits":16,"maxRate":96000}]}"""
        Bench.gapless = false
        player.playIndex(1)
        until("rechazada") { player.message != null && !player.busy }
        drained()
        assertEquals(1, player.index)
        assertNull(player.path)
        assertNotEquals(true, player.live?.let { it.position > 0 })
        assertFalse("no retiene el sonido", Bench.focus)
        assertFalse(player.isActive())
        assertEquals(Player.VolumeControl.NONE, player.volumeControl)
        assertEquals(0.0, player.positionSeconds(), 0.0)
        // Con el permiso para reducirla, Reproducir la abre.
        player.changeReduceBits(true)
        player.play()
        until("música") { Bench.sounding }
        assertEquals(1, player.index)
    }
}
