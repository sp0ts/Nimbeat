package app.nimbeat.player

import app.nimbeat.player.Player.VolumeMode
import app.nimbeat.player.PlayerStartTest.Bench
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** D-341: cuándo se le piden 24 bits o más al DAC, y qué dice la ruta. Los bytes los revisa `testUsbProcessed`, en el motor. */
class PlayerDepthTest : PlayerRig() {
    private fun start(mode: VolumeMode, hardware: Boolean, setup: (Player) -> Unit = {}) {
        Bench.reset()
        focusAnswer(true)
        Bench.hardware = hardware
        plugDac()
        profile(mode, bar(-20.0))
        player = Player(context)
        setup(player)
        player.setQueue(tracks)
        until("abierta") { player.playing && !player.busy }
    }

    @Test fun moreBitsOnlyWhenNimbeatWillProcess() {
        val cases = listOf(
            Triple(VolumeMode.SOFTWARE, true, true), Triple(VolumeMode.SOFTWARE, false, true),
            Triple(VolumeMode.AUTO, false, true),      // cae en Software
            Triple(VolumeMode.AUTO, true, false),      // lo lleva el DAC: como siempre
            Triple(VolumeMode.DAC, true, false), Triple(VolumeMode.DAC, false, false),
        )
        for ((mode, hardware, wide) in cases) {
            start(mode, hardware)
            assertEquals("$mode, volumen por USB $hardware", wide, Bench.processed)
            closePlayer()
        }
        val processing = listOf<Pair<String, (Player) -> Unit>>(
            "ecualizador" to { p -> p.updateDsp(p.dsp.copy(eqOn = true, preset = Eq.BUILT_IN.first { !it.flat })) },
            "crossfeed" to { p -> p.updateDsp(p.dsp.copy(crossfeed = 2)) },
            "balance" to { p -> p.updateDsp(p.dsp.copy(balance = 0.25)) },
            "ReplayGain" to { p -> p.changeReplayGain(Player.RgMode.TRACK) },
        )
        for ((what, turnOn) in processing) {
            start(VolumeMode.AUTO, true, turnOn)
            assertTrue(what, Bench.processed)
            closePlayer()
            context.getSharedPreferences("player", android.content.Context.MODE_PRIVATE).edit().clear().commit()
        }
    }

    /** Se decide al abrir: ni la barra ni el ecualizador reabren la salida. */
    @Test fun theBarAndTheEqualizerDoNotReopen() {
        start(VolumeMode.AUTO, true)
        until("música") { Bench.sounding }
        val opened = Bench.calls.count { it == "usbStart" }
        player.setVolume(0.3f)
        player.updateDsp(player.dsp.copy(crossfeed = 2))
        player.changeReplayGain(Player.RgMode.TRACK)
        drained()
        assertTrue(Bench.sounding)
        assertEquals(opened, Bench.calls.count { it == "usbStart" })
        assertFalse(Bench.processed)
    }

    /** Una canción de 16 en un cable de 24: intacta al 100 %, y con el volumen bajo el dither es a 24. */
    @Test fun thePathTellsTheRealBits() {
        Bench.hardware = false
        Bench.usb = """{"mode":"asíncrono","bits":24,"confirmedRate":44100}"""
        Bench.source = """{"codec":"FLAC","kind":"PCM","sampleRate":44100,"channels":2,"bits":16,"seconds":200.0,"lossless":true,"floatSource":false,"bitrate":0"""
        fun signal(why: String) = """{"sourceRate":44100,"sourceBits":16,"sentRate":44100,"sentBits":24,"conversion":"none","conversionText":"","gainDb":0,"processing":[$why]}"""
        Bench.wire = ",\"sampleRate\":44100,\"validBits\":16,\"signal\":" + signal("")
        Bench.engine = ",\"heard\":" + signal("")
        plugDac()
        profile(VolumeMode.AUTO, 1f)
        playing()
        assertEquals(Player.Level.PATH_BIT_PERFECT, player.path!!.level)
        val wire = player.path!!.stages.first { it.title == "Motor" }.detail
        assertTrue(wire, "24" in wire && text(app.nimbeat.R.string.pl_padded, 16, 24).trim() in wire)
        Bench.engine = ",\"heard\":" + signal("\"volume\"")
        player.setVolume(bar(-24.0))
        player.commitVolume()
        assertEquals(Player.Level.DIGITAL_VOLUME, player.path!!.level)
        val volume = player.path!!.stages.first { it.title == "Volumen" }.detail
        assertTrue(volume, text(app.nimbeat.R.string.pl_tpdf, 24).trim() in volume)
    }
}
