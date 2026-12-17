package app.nimbeat.ui

import app.nimbeat.player.Player
import org.junit.Assert.assertEquals
import org.junit.Test

/** D-158: los pasos de la ruta con nombres claros y un resumen que no promete de más. */
class SignalPathTextTest {
    @Test fun stepNames() {
        assertEquals("Archivo", stepName("Origen"))
        assertEquals("Decodificación", stepName("Decodificador"))
        assertEquals("Proceso · Ecualizador", stepName("Ecualizador"))
        assertEquals("Salida", stepName("Salida"))
        assertEquals("Volumen", stepName("Volumen"))
    }

    @Test fun summaryOnlyClaimsUnchangedWhenConfirmed() {
        assertEquals("6 pasos · nada cambió", pathSummary(6, Player.Level.PATH_BIT_PERFECT))
        assertEquals("5 pasos · bit-perfect solicitado", pathSummary(5, Player.Level.BIT_PERFECT_REQUESTED))
        assertEquals("7 pasos · android remuestrea", pathSummary(7, Player.Level.RESAMPLED))
        assertEquals("3 pasos · sin datos del motor", pathSummary(3, null))
    }
}
