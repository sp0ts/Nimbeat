package app.nimbeat.player

import android.content.Context
import android.media.AudioDeviceInfo
import androidx.compose.runtime.snapshots.Snapshot
import app.nimbeat.R
import app.nimbeat.player.PlayerStartTest.Bench
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.AudioDeviceInfoBuilder
import org.robolectric.shadows.ShadowBuild

/** El reproductor con audífonos Bluetooth (D-139, D-345, D-346): su clave, el códec que se pide y lo que se cuenta de él. */
// Con la aplicación de verdad habría dos reproductores, y los dos pedirían el códec.
@Config(shadows = [BtStage.Headset::class], application = android.app.Application::class)
class PlayerBluetoothTest : PlayerRig() {
    private val prefs get() = context.getSharedPreferences("player", Context.MODE_PRIVATE)
    private val said get() = player.btSaid[BtStage.KEY]
    private val bluetooth get() = player.path!!.stages.single { it.title == "Bluetooth" }.detail
    private fun starts() = synchronized(Bench.calls) { Bench.calls.count { it == "androidStart" } }

    @Before fun headset() { BtStage.reset(); Bench.androidOpened = """{"sampleRate":96000,"format":"float"}""" }

    private fun ready(p: BtProfile? = null) {
        BtStage.allow(); if (android.os.Build.VERSION.SDK_INT >= 34) BtStage.authorize()
        BtStage.connect(BtStage.ADDRESS)
        p?.let { prefs.edit().putString("btCodec:${BtStage.KEY}", it.json()).commit() }
    }
    private fun fixed(rate: Int = 96_000, ldac: Long = 0) = BtProfile(BtProfile.Mode.FIXED, BtCodecs.LDAC, rate, 24, ldac)

    // ---------------------------------------------------------------- la clave

    private fun grantWhilePlaying(before: String, key: String, after: () -> Unit) {
        BtStage.forbid(); BtStage.connect(before)
        prefs.edit().putString("dsp:$key", Eq.toJson(Eq.Settings(crossfeed = 3)).toString()).putString("btCodec:$key", fixed().json()).commit()
        playing()
        assertEquals(key, player.localKey)
        player.rename(key, "Los míos")
        val starts = starts()
        BtStage.allow(); after()
        player.permissionsChanged()
        until("la clave con la dirección") { Snapshot.sendApplyNotifications(); player.localKey == BtStage.KEY && player.dspKey == BtStage.KEY }
        assertEquals("Los míos", player.nameOf(player.localOutputs.single { it.kind == Player.LocalKind.BLUETOOTH }))
        assertEquals(3, player.dsp.crossfeed)
        assertEquals(fixed(), player.btProfileOf(BtStage.KEY))
        assertEquals(BtStage.KEY, player.outputKey(key))
        assertTrue("sigue sonando", Bench.sounding && player.playing && !player.paused)
        assertEquals("sin reabrir la salida", starts, starts())
        assertEquals("sin pedir nada", 0, BtStage.asked.size)
        BtStage.authorize()
        player.next()
        until("la siguiente") { player.index == 1 && Bench.sounding && !player.busy }
        assertNull(player.message)
    }

    @Test fun permissionWhilePlayingKeepsEverythingFromAMaskedAddress() =
        grantWhilePlaying(BtStage.MASKED, "bt:" + BtStage.MASKED) { BtStage.connect(BtStage.ADDRESS, tell = false) }

    @Test fun permissionWhilePlayingKeepsEverythingFromAnEmptyAddress() =
        grantWhilePlaying("", "bt:" + BtStage.NAME) { BtStage.connect(BtStage.ADDRESS, tell = false) }

    /** Recién dado el permiso, Android puede seguir dando la dirección tapada: se busca entre los emparejados. */
    @Test fun aStillMaskedAddressIsFoundAmongThePairedOnes() = grantWhilePlaying(BtStage.MASKED, "bt:" + BtStage.MASKED) { BtStage.bond() }
    @Test fun aStillEmptyAddressIsFoundAmongThePairedOnes() = grantWhilePlaying("", "bt:" + BtStage.NAME) { BtStage.bond() }

    /** Elegidos a mano, con otra salida que Android preferiría: siguen siendo la salida al cambiar su clave. */
    @Test fun permissionKeepsTheHeadphonesChosenByHand() {
        BtStage.forbid(); BtStage.connect(BtStage.MASKED)
        shadowOf(am).addOutputDevice(AudioDeviceInfoBuilder.newBuilder().setType(AudioDeviceInfo.TYPE_WIRED_HEADPHONES).build(), true)
        player = Player(context)
        player.selectLocal("bt:" + BtStage.MASKED); settle()
        player.setQueue(tracks, 0)
        until("música") { Bench.sounding && player.playing && !player.busy }
        assertEquals("bt:" + BtStage.MASKED, player.localKey)
        BtStage.allow(); BtStage.authorize(); BtStage.connect(BtStage.ADDRESS, tell = false)
        player.permissionsChanged(); settle()
        assertEquals(BtStage.KEY, player.localKey)
        player.next()
        until("la siguiente") { player.index == 1 && Bench.sounding && !player.busy }
        assertEquals(BtStage.KEY, player.localKey)
    }

    /** Al dar el permiso, el aviso de que falta se va en el momento, sin tocar la música. */
    @Test fun theMissingPermissionWarningGoesAwayAtOnce() {
        BtStage.forbid(); BtStage.connect(BtStage.MASKED)
        prefs.edit().putString("btCodec:bt:" + BtStage.MASKED, BtProfile(BtProfile.Mode.FOLLOW, ldac = 1000).json()).commit()
        playing()
        assertTrue(player.warning, "falta el permiso" in player.warning!!)
        assertTrue(player.btSaid.values.any { "falta el permiso" in it })
        val starts = starts()
        BtStage.allow(); BtStage.authorize(); BtStage.connect(BtStage.ADDRESS, tell = false)
        player.permissionsChanged()
        assertNull(player.warning)
        assertNull(player.btNote)
        assertFalse(player.btSaid.values.any { "falta el permiso" in it })
        assertFalse(player.path!!.note.orEmpty(), "falta el permiso" in player.path!!.note.orEmpty())
        until("el códec") { player.btPlaying != null }
        assertEquals(starts, starts())
        assertTrue(Bench.sounding && !player.paused)
    }

    @Test fun whatWasSavedWithTheAddressIsNotOverwritten() {
        prefs.edit().putString("names", """{"${BtStage.KEY}":"Con dirección","bt:${BtStage.MASKED}":"Tapada"}""").commit()
        ready()
        player = Player(context)
        assertEquals("Con dirección", player.nameOf(player.localOutputs.single { it.kind == Player.LocalKind.BLUETOOTH }))
    }

    // ---------------------------------------------------------------- lo que se dice

    @Test fun thePathShowsTheRequestedKbpsWithoutCallingThemMeasured() {
        ready(fixed(ldac = 1000)); playing()
        assertTrue(bluetooth, bluetooth.startsWith("Códec LDAC 990 kbps (pedido) · 24 bit / 96 kHz"))
        assertTrue(bluetooth, "no confirma" in bluetooth)
    }

    @Test fun at44_1TheKbpsAre909() {
        ready(fixed(rate = 44_100, ldac = 1000)); Bench.wire = ""","sampleRate":44100"""
        playing()
        assertTrue(bluetooth, "LDAC 909 kbps (pedido) · 24 bit / 44,1 kHz" in bluetooth)
    }

    @Test fun aPhoneThatTellsTheQualityIsBelieved() {
        BtStage.tellsQuality = true
        ready(fixed(ldac = 1001)); playing()
        assertTrue(bluetooth, "LDAC 660 kbps · 24 bit" in bluetooth)
        assertFalse(bluetooth, "confirma" in bluetooth)
    }

    @Test fun inAndroidModeTheCodecIsShownAndNotTouched() {
        BtStage.current = BtStage.Raw(BtCodecs.AAC, 0x1, 0x1)
        ready(); playing()
        until("el códec") { player.btPlaying != null }
        assertTrue(bluetooth, bluetooth.startsWith("Códec AAC · 16 bit / 44,1 kHz"))
        assertTrue(bluetooth, "Android no informa los kbps de AAC" in bluetooth)
        assertEquals(0, BtStage.asked.size)
    }

    @Test fun leAudioIsLeftAlone() {
        ready(fixed(ldac = 1000)); BtStage.connect(BtStage.ADDRESS, AudioDeviceInfo.TYPE_BLE_HEADSET)
        playing()
        settle()
        assertTrue(player.localOutputs.single { it.kind == Player.LocalKind.BLUETOOTH }.leAudio)
        assertEquals(0, BtStage.asked.size)
        assertNull(player.warning)
    }

    // ---------------------------------------------------------------- aplicar ahora

    @Test fun nothingToChangeSaysSoAndDoesNotReopen() {
        BtStage.tellsQuality = true
        ready(fixed(ldac = 1000)); playing()
        val starts = starts()
        player.applyBtNow(BtStage.KEY)
        until("decirlo") { said == text(R.string.bt_said_same, "LDAC 990 kbps · 24 bit / 96 kHz") }
        settle()
        assertEquals(starts, starts())
        assertEquals("no se pide dos veces", 1, BtStage.asked.size)
    }

    /** Si Android no dice la calidad, no se sabe si sigue: «Aplicar ahora» la pide y no dice que ya estaba. */
    @Test fun anUnconfirmedQualityIsAlwaysRequested() {
        ready(fixed(ldac = 1000)); player = Player(context)
        repeat(2) { n ->
            player.applyBtNow(BtStage.KEY)
            until("pedida ${n + 1}") { BtStage.asked.size == n + 1 }
            until("decirlo") { said == text(R.string.bt_said_done, "LDAC 990 kbps (pedido) · 24 bit / 96 kHz") }
        }
    }

    @Test fun anUnconfirmedQualityIsRequestedWhilePlayingWithASingleReopen() {
        ready(fixed(ldac = 1000)); playing()
        val starts = starts()
        repeat(3) { player.applyBtNow(BtStage.KEY) }
        until("pedida") { BtStage.asked.size == 2 }
        until("decirlo") { said == text(R.string.bt_said_done, "LDAC 990 kbps (pedido) · 24 bit / 96 kHz") }
        until("música") { Bench.sounding && !player.busy }
        live(2000)
        assertEquals("tres pulsaciones seguidas, un corte", starts + 1, starts())
        assertEquals(2, BtStage.asked.size)
        val opened = starts()
        player.setQueue(tracks, 1)   // vuelve a abrir la salida
        until("la siguiente") { starts() == opened + 1 && player.index == 1 && Bench.sounding && !player.busy }
        assertEquals("otra canción no la pide otra vez", 2, BtStage.asked.size)
    }

    /** Quedó AAC, y después Android pasa solo a LDAC: esa calidad no la pidió nadie. */
    @Test fun aQualityThatNeverGotToLdacIsNotShownAsRequested() {
        BtStage.current = BtStage.Raw(BtCodecs.AAC, 0x1, 0x1); BtStage.stubborn = true
        ready(); player = Player(context)
        player.setBtProfile(BtStage.KEY, fixed(ldac = 1000))
        until("quedó AAC") { said?.contains("pero quedó AAC") == true }
        BtStage.stubborn = false; BtStage.current = BtStage.Raw(BtCodecs.LDAC, 0x8, 0x2)
        read()
        assertEquals("LDAC · 24 bit / 96 kHz", player.btStatus[BtStage.KEY]!!.current.text)
        player.applyBtNow(BtStage.KEY)
        until("pedida") { BtStage.asked.size == 2 }
    }

    /** Android pasa a AAC y vuelve a LDAC por su cuenta: ya no se sabe con qué calidad. */
    @Test fun leavingLdacForgetsTheRequestedQuality() {
        ready(); player = Player(context)
        player.setBtProfile(BtStage.KEY, fixed(ldac = 1000))
        until("pedida") { said?.startsWith("Listo") == true }
        read()
        assertEquals("LDAC 990 kbps (pedido) · 24 bit / 96 kHz", player.btStatus[BtStage.KEY]!!.current.text)
        BtStage.current = BtStage.Raw(BtCodecs.AAC, 0x1, 0x1); read()
        BtStage.current = BtStage.Raw(BtCodecs.LDAC, 0x8, 0x2); read()
        assertEquals("LDAC · 24 bit / 96 kHz", player.btStatus[BtStage.KEY]!!.current.text)
    }
    private fun read() {
        val done = kotlinx.coroutines.MainScope().launch { player.refreshBt(BtStage.KEY) }
        until("leído") { done.isCompleted }
    }

    /** Los audífonos dejan de contestar a mitad del pedido: no se sabe cómo quedó, y no se culpa a nadie. */
    @Test fun headphonesThatLeaveWhileApplyingAreNotBlamed() {
        ready(); player = Player(context); BtStage.mutesAfterAsk = true
        player.setBtProfile(BtStage.KEY, fixed(ldac = 1000))
        until("pedida") { BtStage.asked.isNotEmpty() }
        BtStage.disconnect()
        until("decirlo") { said == "Se pidió LDAC 990 kbps · 24 bit / 96 kHz, pero los audífonos se desconectaron y no se sabe si quedó." }
        val report = player.report()
        assertFalse("la dirección, tapada también cuando ya se fueron:\n$report", BtStage.ADDRESS in report)
        assertTrue(report, "Códec Bluetooth (bt:${BtStage.MASKED})" in report)
    }

    @Test fun anAnswerThatNeverComesWhilePlayingIsNotAFailure() {
        ready(fixed(ldac = 1000)); playing(); BtStage.mutesAfterAsk = true
        player.setBtProfile(BtStage.KEY, fixed(ldac = 1002))
        val told = "Se pidió LDAC 330 kbps · 24 bit / 96 kHz, pero no se pudo comprobar si quedó: Android no respondió."
        until("decirlo") { said == told }
        until("música") { Bench.sounding && !player.busy }
        assertEquals(told, player.warning)
        BtStage.mutesAfterAsk = false; BtStage.mute = false
        read()
        assertEquals("sin saber cómo quedó, no se da por pedida", "LDAC · 24 bit / 96 kHz", player.btStatus[BtStage.KEY]!!.current.text)
    }

    @Test fun aChangeReopensAndSaysHowItEnded() {
        ready(fixed(ldac = 1000)); playing()
        player.setBtProfile(BtStage.KEY, fixed(ldac = 1002))
        until("decirlo") { said == text(R.string.bt_said_done, "LDAC 330 kbps (pedido) · 24 bit / 96 kHz") }
        until("música") { Bench.sounding && !player.busy }
        assertEquals(1002L, BtStage.asked.last().s1)
    }

    @Test fun aPhoneThatForbidsItIsExplainedWithoutJargon() {
        ready(); player = Player(context)
        BtStage.refuses = "no CDM association for ${BtStage.ADDRESS}"
        player.setBtProfile(BtStage.KEY, fixed(ldac = 1000))
        until("decirlo") { said == text(R.string.bt_said_no, text(R.string.bt_not_allowed)) }
    }

    @Test fun aCodecThatDoesNotMoveIsExplained() {
        ready(); BtStage.stubborn = true; player = Player(context)
        player.setBtProfile(BtStage.KEY, fixed(ldac = 1000))
        until("decirlo") { said?.startsWith("Se pidió LDAC 990 kbps · 24 bit / 96 kHz pero quedó LDAC") == true }
    }

    @Test fun followWithNothingPlayingWaitsForASong() {
        ready(); player = Player(context)
        player.setBtProfile(BtStage.KEY, BtProfile(BtProfile.Mode.FOLLOW, ldac = 1000))
        until("decirlo") { said == text(R.string.bt_said_later) }
        assertEquals(0, BtStage.asked.size)
    }

    @Test fun onlyTheLastOfSeveralQuickChoicesIsRequested() {
        ready(fixed(ldac = 1000)); player = Player(context)
        listOf(1000L, 1001, 1002).forEach { player.setBtProfile(BtStage.KEY, fixed(ldac = it)) }
        until("la última") { said == text(R.string.bt_said_done, "LDAC 330 kbps (pedido) · 24 bit / 96 kHz") }
        assertEquals(listOf(1002L), BtStage.asked.map { it.s1 })
    }

    /** Si los audífonos se van y vuelven, la calidad se pide otra vez. Un corte de un segundo es el cambio de códec mismo. */
    @Test fun theQualityIsRequestedAgainAfterReconnectingButNotAfterABlink() {
        ready(fixed(ldac = 1000)); player = Player(context)
        player.applyBtNow(BtStage.KEY)
        until("pedida") { said?.startsWith("Listo") == true }
        BtStage.disconnect(); pass(1000); BtStage.connect(BtStage.ADDRESS); live(6000)
        assertEquals(1, BtStage.asked.size)
        BtStage.disconnect(); pass(60_000); BtStage.connect(BtStage.ADDRESS); live(6000)
        assertEquals(2, BtStage.asked.size)
    }

    /** Apagarlos y encenderlos en segundos también es reconectar: se distingue del corte que provoca el propio pedido. */
    @Test fun aQuickRealReconnectionRequestsItAgainOnlyOnce() {
        ready(fixed(ldac = 1000)); player = Player(context)
        player.applyBtNow(BtStage.KEY)
        until("pedida") { said?.startsWith("Listo") == true }
        live(20_000)
        BtStage.disconnect(); pass(5000); BtStage.connect(BtStage.ADDRESS)
        until("pedida otra vez") { BtStage.asked.size == 2 }
        until("respondida") { said?.startsWith("Listo") == true }
        // Ese pedido corta la conexión un momento: no es otra reconexión, o se pediría sin fin.
        repeat(2) { BtStage.disconnect(); pass(1500); BtStage.connect(BtStage.ADDRESS); live(3000) }
        live(20_000)
        assertEquals(2, BtStage.asked.size)
    }

    /** Se fueron y volvieron entre dos miradas: solo cambia el número que les da Android. */
    @Test fun aReconnectionBetweenTwoLooksCounts() {
        ready(fixed(ldac = 1000)); player = Player(context)
        player.applyBtNow(BtStage.KEY)
        until("pedida") { said?.startsWith("Listo") == true }
        live(20_000)
        BtStage.connect(BtStage.ADDRESS, id = 77)
        until("pedida otra vez") { BtStage.asked.size == 2 }
    }

    // ---------------------------------------------------------------- pedidos que cortan la conexión

    /** Con el reloj de la prueba también en lo que se espera la respuesta de Android. */
    private fun onTheClock() { player.bt.pause = { ms -> withContext(Dispatchers.Main) { delay(ms) } } }
    private fun tick(ms: Long) { var left = ms; while (left > 0) { pass(100); Thread.sleep(1); left -= 100 }; idle() }

    /** Unos audífonos a los que cada pedido del códec les corta la conexión [gap] ms. Con [noisy], Android avisa. Pasan [ms] de reloj. */
    private fun cutting(ms: Long, gap: Long, noisy: Boolean = false) {
        var left = ms
        var seen = BtStage.asked.size
        fun go(n: Long) { tick(n); left -= n }
        while (left > 0) {
            go(100)
            if (BtStage.asked.size == seen) continue
            seen = BtStage.asked.size
            go(300)
            if (noisy) becomingNoisy()
            BtStage.disconnect()
            if (player.playing) Bench.android = DIED
            go(gap)
            BtStage.mute = false; Bench.android = ""
            BtStage.connect(BtStage.ADDRESS)
        }
    }

    private val DIED = """{"running":false,"finished":false,"disconnected":true,"died":true,"stage":"callback","code":-899,"error":"D"}"""
    private enum class Answers { NOTHING, AAC, NO_QUALITY }

    /**
     * El corte que provoca un pedido no provoca otro, dure lo que dure y conteste Android lo que conteste. Reconectar de verdad y
     * «Aplicar ahora» lo piden otra vez.
     */
    private fun asksOnce(mode: BtProfile.Mode, sounding: Boolean, noisy: Boolean = false) {
        for (answer in Answers.entries) for (gap in if (noisy) listOf(1_000L, 5_000, 15_000) else listOf(1_000L, 3_000, 5_000, 9_000, 15_000)) {
            val case = "$mode, sonando=$sounding, aviso=$noisy, $answer, corte de $gap ms"
            BtStage.reset(); Bench.reset(); focusAnswer(true); prefs.edit().clear().commit()
            Bench.androidOpened = """{"sampleRate":96000,"format":"float"}"""
            if (answer == Answers.AAC) { BtStage.current = BtStage.Raw(BtCodecs.AAC, 0x1, 0x1); BtStage.stubborn = true }
            BtStage.mutesAfterAsk = answer == Answers.NOTHING
            ready(fixed(ldac = 1000).copy(mode = mode))
            player = Player(context); onTheClock()
            if (sounding) player.setQueue(tracks) else player.applyBtNow(BtStage.KEY)
            val lasts = gap + 10_000
            cutting(lasts, gap, noisy)
            assertEquals(case, 1, BtStage.asked.size)
            if (answer == Answers.AAC || answer == Answers.NOTHING && gap > 3_000) assertFalse("$case: no se afirma que quedó: $said", said!!.startsWith("Listo"))
            if (sounding) {   // seguir la canción tampoco lo pide otra vez
                if (!player.isActive()) player.play()
                cutting(lasts, gap, noisy)
                assertTrue(case, Bench.sounding && player.isActive())
                assertEquals("$case, al seguir", 1, BtStage.asked.size)
            }
            Bench.android = DIED; BtStage.disconnect(); tick(60_000); Bench.android = ""; BtStage.connect(BtStage.ADDRESS)
            if (mode == BtProfile.Mode.FOLLOW) { tick(2_000); player.play() }
            cutting(lasts, gap, noisy)
            assertEquals("$case, al reconectar", 2, BtStage.asked.size)
            player.applyBtNow(BtStage.KEY)
            cutting(lasts, gap, noisy)
            if (mode == BtProfile.Mode.FIXED || player.isActive()) assertEquals("$case, Aplicar ahora", 3, BtStage.asked.size)
            assertFalse(case, player.busy)
            closePlayer(); BtStage.disconnect(false)
        }
    }

    @Test fun aRequestThatCutsTheConnectionIsNotRepeated() = asksOnce(BtProfile.Mode.FIXED, false)
    @Test fun norWhilePlaying() = asksOnce(BtProfile.Mode.FIXED, true)
    @Test fun norFollowingTheSong() = asksOnce(BtProfile.Mode.FOLLOW, true)
    @Test fun norWhenAndroidWarnsTheyLeave() = asksOnce(BtProfile.Mode.FIXED, true, noisy = true)

    /** Cortes tan largos que parecen otra conexión: deja de pedirlo solo, y lo dice. */
    @Test fun requestsThatKeepDisconnectingThemStopAndSaySo() {
        BtStage.mutesAfterAsk = true
        ready(fixed(ldac = 1000))
        player = Player(context); onTheClock()
        player.applyBtNow(BtStage.KEY)
        cutting(400_000, 45_000)
        assertEquals(2, BtStage.asked.size)
        assertEquals(text(R.string.bt_said_gave_up), said)
        BtStage.mutesAfterAsk = false
        player.setQueue(tracks)
        until("música") { Bench.sounding && !player.busy }
        assertEquals("empezar una canción tampoco lo pide", 2, BtStage.asked.size)
        assertEquals(text(R.string.bt_said_gave_up), player.warning)
        player.applyBtNow(BtStage.KEY)
        until("Aplicar ahora") { said == text(R.string.bt_said_done, "LDAC 990 kbps (pedido) · 24 bit / 96 kHz") }
        assertEquals(3, BtStage.asked.size)
    }

    /** Contestó que quedó, y después se cortaron un buen rato: ya no se sabe. */
    @Test fun aLongCutAfterTheAnswerIsNotClaimedAsDone() {
        ready(fixed(ldac = 1000)); player = Player(context); onTheClock()
        player.applyBtNow(BtStage.KEY)
        until("quedó") { said?.startsWith("Listo") == true }
        BtStage.disconnect(); tick(12_000); BtStage.connect(BtStage.ADDRESS); tick(5_000)
        assertEquals(text(R.string.bt_said_gone, "LDAC 990 kbps · 24 bit / 96 kHz"), said)
        read()
        assertEquals("LDAC · 24 bit / 96 kHz", player.btStatus[BtStage.KEY]!!.current.text)
        assertEquals(1, BtStage.asked.size)
    }

    /** Quedó en AAC: cada canción lo dice, sin pedirlo otra vez ni esperar la respuesta. */
    @Test fun aCodecThatStaysIsToldOnEverySongWithoutAskingAgain() {
        BtStage.current = BtStage.Raw(BtCodecs.AAC, 0x1, 0x1); BtStage.stubborn = true
        ready(fixed(ldac = 1000)); playing()
        val why = "Se pidió LDAC 990 kbps · 24 bit / 96 kHz pero quedó AAC · 16 bit / 44,1 kHz: estos audífonos o el teléfono no lo permiten."
        assertEquals(why, player.btNote)
        player.setQueue(tracks, 1)
        until("la siguiente") { player.index == 1 && Bench.sounding && !player.busy }
        assertEquals(why, player.btNote)
        assertEquals(1, BtStage.asked.size)
    }

    // ---------------------------------------------------------------- Diagnóstico y versiones de Android

    @Test fun theReportHasTheRawValuesAndNotTheAddress() {
        BtStage.current = BtStage.Raw(BtCodecs.LDAC, 0x8, 0x2, 0, 7, 8, 9)
        ready(); playing()
        until("el códec") { player.btPlaying != null }
        BtStage.refuses = "no association for ${BtStage.ADDRESS}"
        player.setBtProfile(BtStage.KEY, fixed(rate = 48_000))
        until("negado") { said?.startsWith("No se pudo") == true }
        val report = player.report()
        assertTrue(report, "tipo 4 · frecuencia 0x8 · bits 0x2 · canales 0x2 · codecSpecific1 a 4: 0, 7, 8, 9" in report)
        assertTrue(report, BtStage.MASKED in report)
        assertFalse(report, BtStage.ADDRESS in report)
    }

    private fun readsAndAsks() {
        ready(); player = Player(context)
        player.setBtProfile(BtStage.KEY, fixed(ldac = 1000))
        until("aplicado") { said == text(R.string.bt_said_done, "LDAC 990 kbps (pedido) · 24 bit / 96 kHz") }
        val r = BtStage.asked.single()
        assertEquals("4 8 2 1000", "${r.type} ${r.rates} ${r.bits} ${r.s1}")
        assertEquals(listOf("SBC", "AAC", "LDAC"), player.btStatus[BtStage.KEY]!!.selectable.map { it.name })
    }
    @Test @Config(sdk = [28]) fun android9() = readsAndAsks()
    @Test @Config(sdk = [31]) fun android12() = readsAndAsks()
    @Test @Config(sdk = [33]) fun android13() = readsAndAsks()
    @Test @Config(sdk = [36]) fun android16() = readsAndAsks()

    private fun nameOfOdd(name: String?): String {
        BtStage.current = BtStage.Raw(255, 0x8, 0x2, name = name)
        ready(); playing()
        until("el códec") { player.btPlaying != null }
        assertFalse(bluetooth, "255" in bluetooth)
        return player.btPlaying!!.name
    }
    @Test @Config(sdk = [36]) fun samsungsCodecHasAName() = assertEquals("Samsung SSC", nameOfOdd("SSC_UHQ"))
    @Test fun anUnnamedCodecOnASamsung() { ShadowBuild.setManufacturer("samsung"); assertEquals(text(R.string.bt_codec_samsung), nameOfOdd(null)) }
    @Test fun anUnnamedCodecElsewhere() = assertEquals(text(R.string.bt_codec_other), nameOfOdd(null))

    /** Con el teléfono en español de México, Android escribe 44.1; la app, siempre con coma. */
    @Test @Config(qualifiers = "es-rMX") fun spanishAlwaysUsesAComma() {
        assertEquals("44,1 kHz", Player.khz(44_100))
        assertTrue("44,1 kHz" in BtCodecs.Config(BtCodecs.AAC, 0x1, 0x1, 2, 0).text)
    }
}
