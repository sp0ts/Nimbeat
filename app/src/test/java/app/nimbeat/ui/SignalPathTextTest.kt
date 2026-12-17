package app.nimbeat.ui

import app.nimbeat.player.Player
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** D-158: los pasos de la ruta con nombres claros y un resumen que no promete de más. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "es", application = android.app.Application::class)
class SignalPathTextTest {
    // Los textos vienen de los recursos: sin una actividad, str() usa los del sistema, que Robolectric arma con el idioma pedido.
    @org.junit.Before fun res() { UiText.res = org.robolectric.RuntimeEnvironment.getApplication().resources }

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
