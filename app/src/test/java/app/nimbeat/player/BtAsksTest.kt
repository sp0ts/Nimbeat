package app.nimbeat.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** D-346: el corte que provoca un pedido del códec no trae otro pedido. */
class BtAsksTest {
    private var now = 0L
    private val asks = BtAsks { now }
    private val key = BtStage.KEY
    private fun want(rate: Int = 0x8) = BtCodecs.Config(BtCodecs.LDAC, rate, 0x2, 2, 1000)

    /** Lo que hace Nimbeat al volver los audífonos, o al empezar otra canción ([once] = false). */
    private fun asksAlone(w: BtCodecs.Config = want(), once: Boolean = true, refused: Boolean = false): Boolean {
        if (!asks.may(key, w, once)) return false
        asks.begin(key, w); now += 3_000; asks.end(key, refused)
        return true
    }
    private fun cut(ms: Long, after: Long = 500): BtAsks.Back? { now += after; asks.gone(key); now += ms; return asks.back(key) }

    @Test fun oneRequestPerConnectionWhateverTheCut() = listOf(1_000L, 3_000, 5_000, 9_000, 15_000, 30_000).forEach { ms ->
        asks.forget(key); now += 100_000
        assertTrue(asksAlone())
        repeat(20) {
            assertEquals(if (ms <= 8_000) BtAsks.Back.BLINK else BtAsks.Back.LOST, cut(ms))
            now += 1_500
            assertFalse("corte de $ms", asksAlone())
        }
    }

    /** Un corte tan largo que parece otra conexión: tampoco sigue sin fin. */
    @Test fun evenEndlessCutsStop() = listOf(31_000L, 60_000, 600_000).forEach { ms ->
        now += 1_000_000; asks.gone(key); now += 60_000; asks.back(key)
        var asked = 0
        repeat(50) { if (asksAlone()) asked++; cut(ms); now += 1_500 }
        assertEquals("cortes de $ms", BtAsks.MOST_CUTS, asked)
        assertTrue(asks.gaveUp(key))
        asks.forget(key)
        assertTrue("la persona lo pide", asksAlone())
    }

    /** Se va durante el pedido, y Android ni siquiera termina de contestar cuando ya volvió. */
    @Test fun aCutDuringTheRequestIsItsOwn() {
        asks.begin(key, want()); now += 200; asks.gone(key); now += 1_000
        assertEquals(BtAsks.Back.BLINK, asks.back(key))
        now += 1_800; asks.end(key, false)
        assertFalse(asksAlone())
    }

    @Test fun aRealReconnectionAsksOnceMore() {
        assertTrue(asksAlone())
        repeat(5) {
            assertEquals("a los 20 s ya no es del pedido", BtAsks.Back.NEW, cut(5_000, after = 20_000))
            assertTrue(asksAlone()); cut(5_000)
            assertFalse(asksAlone())
        }
        assertEquals("apagados mucho rato justo después de pedirlo", BtAsks.Back.NEW, cut(3_600_000))
        assertTrue(asksAlone())
    }

    /** Según la canción, cada frecuencia se pide; si cada pedido los desconecta, se deja de pedir. */
    @Test fun followingTheSongAsksForEachRateUntilTheCutsRepeat() {
        val rates = listOf(0x1, 0x8)
        repeat(10) { assertTrue(asksAlone(want(rates[it % 2]), once = false)); cut(1_000); assertFalse(asksAlone(want(rates[it % 2]), once = false)); now += 60_000 }
        val asked = (0 until 10).count { val did = asksAlone(want(rates[it % 2]), once = false); if (did) { cut(4_000); cut(4_000) }; now += 60_000; did }
        assertEquals("dos cortes del mismo pedido cuentan como uno", BtAsks.MOST_CUTS, asked)
        now += 60_000; asks.gone(key); now += 5_000; asks.back(key)
        assertTrue("al reconectar de verdad", asksAlone(want(0x1), once = false))
    }

    @Test fun oneBadCutIsForgottenIfTheNextRequestGoesWell() {
        repeat(6) { n -> assertTrue(asksAlone(want(1 shl n), once = false)); if (n % 2 == 0) cut(5_000); now += 60_000 }
        assertFalse(asks.gaveUp(key))
    }

    @Test fun aRefusedRequestCanBeTriedAgainUnlessTheyLeft() {
        assertTrue(asksAlone(refused = true)); assertTrue(asksAlone(refused = true))
        asks.begin(key, want()); asks.gone(key); asks.end(key, true); now += 500; asks.back(key)
        assertFalse(asksAlone())
    }
}
