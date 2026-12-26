package app.nimbeat.ui

import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import app.nimbeat.player.Eq
import app.nimbeat.player.Player
import app.nimbeat.remote.RemoteDevice
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** D-158 y D-269: la ruta, la hoja de Sonido y la franja cuentan los mismos pasos (Source a Output). */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "en", application = android.app.Application::class)
class PathStepsTest {
    private val player by lazy { Player(ApplicationProvider.getApplicationContext<android.app.Application>()) }

    @After fun stop() = player.cancelBackgroundWorkForTest()

    private val flac = Player.Source(codec = "flac", dsd = false, sampleRate = 96_000, channels = 2, bits = 24, seconds = 318.0,
        lossless = true, floatSource = false, bitrate = 4_608_000, dsdMultiple = 0)
    private val dac = "usb:fidelity:q11"

    private fun stage(title: String, detail: String = title) = Player.Stage(title, detail)
    private val file = listOf(stage("Origen"), stage("Decodificador"), stage("Motor"))
    private val onDac = file + stage("Volumen") + stage("Salida")

    private fun play(
        level: Player.Level, stages: List<Player.Stage>, control: Player.VolumeControl = Player.VolumeControl.HARDWARE,
        output: String = dac, source: Player.Source = flac, remote: RemoteDevice? = null,
    ): Player.Path {
        val path = Player.Path(level, null, stages)
        val track = Player.Track(Uri.parse("file:///a.flac"), "a", "f")
        player.showPlayingForTest(listOf(track), 0, 0.0, source, path, "FiiO Q11")
        player.showOutputForTest(key = output, control = control, remote = remote)
        return path
    }

    private fun titles(path: Player.Path) = shownSteps(player, path).map { it.title }
    private fun states(path: Player.Path) = shownSteps(player, path).map { stepState(player, path, it) }
    private fun changed(path: Player.Path) = shownSteps(player, path).withIndex().filter { it.value.changes }.map { it.index + 1 }

    private val six = listOf("Fuente", "Origen", "Decodificador", "Motor", "Volumen", "Salida")

    @Test fun bitPerfectHasSixSteps() {
        val path = play(Player.Level.PATH_BIT_PERFECT, onDac)
        assertEquals(six, titles(path))
        assertEquals(List(6) { StepState.KEEPS }, states(path))
        assertEquals("6 steps · nothing changed", soundSummary(player, path))
    }

    @Test fun equalizerAndCrossfeedShareTheProcessingStep() {
        val path = play(Player.Level.PROCESSED, file + stage("Ecualizador") + stage("Crossfeed") + stage("Volumen") + stage("Salida"))
        player.updateDsp(Eq.Settings(eqOn = true, crossfeed = 2))
        assertEquals(six, titles(path))
        assertEquals(listOf("Motor", "Ecualizador", "Crossfeed"), shownSteps(player, path)[3].parts.map { it.stage.title })
        assertEquals(listOf(4), changed(path))
        assertEquals(StepState.CHANGES, states(path)[3])
        assertEquals("1 of 6 steps changes the sound", soundSummary(player, path))
        assertEquals("Lossless, but step 4 changes the sound", changedStepsText(changed(path), true))
        assertEquals("Lossless, but steps 4 and 5 change the sound", changedStepsText(listOf(4, 5), true))
        assertEquals("Step 4 changes the sound", changedStepsText(listOf(4), false))
    }

    /** D-291: ReplayGain encendido, pero a esta canción no le cambia nada. */
    @Test fun replayGainAtZeroIsNotAChange() {
        val idle = play(Player.Level.BIT_PERFECT_REQUESTED, file + Player.Stage("ReplayGain", "0 dB", applied = false) + stage("Android") + stage("Salida"))
        assertEquals(emptyList<Int>(), changed(idle))
        val active = play(Player.Level.PROCESSED, file + stage("ReplayGain") + stage("Volumen") + stage("Salida"))
        assertEquals(listOf(4), changed(active))
    }

    /** D-292: quitarle bits a la canción es un cambio del paso de proceso, en ámbar. */
    @Test fun fewerBitsIsAChange() {
        val path = play(Player.Level.REDUCED_BITS, onDac)
        assertEquals(listOf(4), changed(path))
        assertEquals(SoundTone.WARN, soundTone(Player.Level.REDUCED_BITS, onDac))
        assertEquals("1 of 6 steps changes the sound", soundSummary(player, path))
    }

    @Test fun bluetoothIsOneOutputStep() {
        val path = play(Player.Level.MIXED, file + stage("Salida") + stage("Bluetooth"), Player.VolumeControl.ANDROID, "bt:wh1000")
        assertEquals(six, titles(path))
        assertEquals(listOf("Salida", "Bluetooth"), shownSteps(player, path).last().parts.map { it.stage.title })
        assertEquals("Android volume", shownSteps(player, path)[4].parts.single().stage.detail)
        assertEquals(StepState.UNKNOWN, states(path)[4])
        assertEquals(StepState.ALTERS, states(path).last())
    }

    @Test fun speakerVolumeIsNeutralAndNotInventedWithoutData() {
        val withVolume = play(Player.Level.MIXED, file + stage("Salida"), Player.VolumeControl.ANDROID, Player.SPEAKER)
        assertEquals(six, titles(withVolume))
        assertEquals(listOf(StepState.UNKNOWN, StepState.UNKNOWN), states(withVolume).takeLast(2))
        val noVolume = play(Player.Level.MIXED, file + stage("Salida"), Player.VolumeControl.NONE, Player.SPEAKER)
        assertEquals(six - "Volumen", titles(noVolume))
    }

    @Test fun androidMixerGoesAfterTheVolumeAndTheWorstPartWins() {
        val path = play(Player.Level.NO_RESAMPLING, file + stage("Android") + stage("Volumen") + stage("Salida"),
            Player.VolumeControl.ANDROID)
        assertEquals(six, titles(path))
        assertEquals(listOf("Android", "Salida"), shownSteps(player, path).last().parts.map { it.stage.title })
        assertEquals(listOf(StepState.CHANGES, StepState.UNKNOWN), states(path).takeLast(2))
    }

    @Test fun dsdWithMqaStaysSixSteps() {
        val dsd = flac.copy(codec = "dsd", dsd = true, sampleRate = 2_822_400, bits = 1, dsdMultiple = 64)
        val path = play(Player.Level.PATH_BIT_PERFECT, onDac.take(1) + stage("MQA") + onDac.drop(1), Player.VolumeControl.FIXED, source = dsd)
        assertEquals(six, titles(path))
        assertEquals(listOf("Origen", "MQA"), shownSteps(player, path)[1].parts.map { it.stage.title })
        assertEquals(List(6) { StepState.KEEPS }, states(path))
    }

    @Test fun networkDeviceKeepsItsOwnSteps() {
        val living = RemoteDevice("fixture:living", "Living room", RemoteDevice.Kind.CAST, "")
        val path = play(Player.Level.REMOTE_ORIGINAL,
            listOf(stage("Origen"), stage("Envío"), stage("Equipo"), stage("Entre canciones"), stage("Volumen")),
            Player.VolumeControl.REMOTE, remote = living)
        assertEquals(listOf("Fuente", "Origen", "Envío", "Equipo", "Entre canciones", "Volumen"), titles(path))
        assertEquals(List(3) { StepState.UNKNOWN }, states(path).takeLast(3))
        // Convertido y procesado: lo aplicado va en un solo paso.
        val processed = play(Player.Level.PROCESSED,
            listOf(stage("Origen"), stage("Envío"), stage("ReplayGain"), stage("Ecualizador"), stage("Equipo"), stage("Entre canciones")),
            Player.VolumeControl.NONE, remote = living)
        assertEquals(listOf("Fuente", "Origen", "Envío", "Motor", "Equipo", "Entre canciones"), titles(processed))
    }
}
