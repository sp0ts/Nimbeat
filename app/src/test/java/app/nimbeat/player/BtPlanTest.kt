package app.nimbeat.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** D-139: qué códec Bluetooth se pide según el perfil de los audífonos. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "es")
class BtPlanTest {
    private fun mask(vararg hz: Int) = hz.fold(0) { m, r -> m or BtCodecs.rateMask(r) }
    private fun bits(vararg b: Int) = b.fold(0) { m, x -> m or BtCodecs.bitsMask(x) }

    private val ldacCap = BtCodecs.Config(BtCodecs.LDAC, mask(44_100, 48_000, 88_200, 96_000), bits(16, 24, 32), 0x2, 0)
    private val aacCap = BtCodecs.Config(BtCodecs.AAC, mask(44_100, 48_000), bits(16), 0x2, 0)
    private val sbcCap = BtCodecs.Config(BtCodecs.SBC, mask(44_100, 48_000), bits(16), 0x3, 0)
    private val aacNow = BtCodecs.Config(BtCodecs.AAC, mask(44_100), bits(16), 0x2, 0)
    private val status = BtCodecs.Status(aacNow, listOf(sbcCap, aacCap, ldacCap), listOf(sbcCap, aacCap, ldacCap))

    @Test fun profileJsonRoundTrip() {
        val p = BtProfile(BtProfile.Mode.FIXED, BtCodecs.LDAC, 96_000, 24, 1000L)
        assertEquals(p, BtProfile.of(p.json()))
        assertEquals(BtProfile(BtProfile.Mode.FOLLOW), BtProfile.of(BtProfile(BtProfile.Mode.FOLLOW).json()))
        assertEquals(BtProfile(), BtProfile.of(null))
        assertEquals(BtProfile(), BtProfile.of("basura"))
    }

    @Test fun configText() {
        val c = BtCodecs.Config(BtCodecs.LDAC, mask(96_000), bits(24), 0x2, 1000L)
        assertEquals("LDAC 990 kbps · 24 bit / 96 kHz", c.text)
        assertEquals("AAC · 16 bit / 44,1 kHz", aacNow.text)
        assertEquals(listOf(44_100, 48_000, 88_200, 96_000), ldacCap.rateList)
        assertEquals(24, BtCodecs.bestBits(ldacCap))
        assertEquals(16, BtCodecs.bestBits(aacCap))
    }

    @Test fun fixedUsesChosenCodecRateBitsAndQuality() {
        val p = BtProfile(BtProfile.Mode.FIXED, BtCodecs.LDAC, 96_000, 24, 1000L)
        val cap = BtPlan.cap(status, p)!!
        assertEquals(BtCodecs.LDAC, cap.type)
        assertEquals(listOf(96_000), BtPlan.rates(status, p, cap))
        val want = BtPlan.want(status, p, cap, 96_000)
        assertEquals("LDAC 990 kbps · 24 bit / 96 kHz", want.text)
        assertFalse(BtPlan.same(status.current, want))
    }

    @Test fun fixedWithoutRateKeepsCurrentIfAllowedElseHighestUpTo96() {
        // Sigue en AAC (el actual): queda la frecuencia actual.
        val keep = BtProfile(BtProfile.Mode.FIXED)
        assertEquals(listOf(44_100), BtPlan.rates(status, keep, BtPlan.cap(status, keep)!!))
        // Pasa a LDAC sin frecuencia elegida y con el actual en una que LDAC no tenga: la más alta hasta 96 kHz.
        val odd = status.copy(current = aacNow.copy(rates = BtCodecs.rateMask(32_000)))
        val ldac = BtProfile(BtProfile.Mode.FIXED, BtCodecs.LDAC)
        assertEquals(listOf(96_000), BtPlan.rates(odd, ldac, BtPlan.cap(odd, ldac)!!))
        // Sin calidad elegida, LDAC queda adaptativo y con 24 bit.
        val want = BtPlan.want(odd, ldac, BtPlan.cap(odd, ldac)!!, 96_000)
        assertEquals(1003L, want.specific1)
        assertEquals(24, want.bitDepth)
    }

    @Test fun followOffersEveryCodecRate() {
        val p = BtProfile(BtProfile.Mode.FOLLOW, BtCodecs.LDAC)
        val cap = BtPlan.cap(status, p)!!
        assertEquals(listOf(44_100, 48_000, 88_200, 96_000), BtPlan.rates(status, p, cap))
        assertEquals("LDAC adaptativo · 24 bit / 44,1 kHz", BtPlan.want(status, p, cap, 44_100).text)
    }

    @Test fun unknownCodecFallsBackToCurrent() {
        val p = BtProfile(BtProfile.Mode.FIXED, BtCodecs.APTX_HD)
        assertEquals(BtCodecs.AAC, BtPlan.cap(status, p)!!.type)
    }

    @Test fun sameIgnoresLdacQualityOnOtherCodecs() {
        assertTrue(BtPlan.same(aacNow, aacNow.copy(specific1 = 5)))
        val l = BtCodecs.Config(BtCodecs.LDAC, mask(96_000), bits(24), 0x2, 1000L)
        assertFalse(BtPlan.same(l, l.copy(specific1 = 1003L)))
    }
}
