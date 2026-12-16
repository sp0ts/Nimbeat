package app.nimbeat.ui

import org.junit.Assert.assertEquals
import org.junit.Test

/** La línea que suena queda en el centro de la vista (D-148). */
class LyricsCentreTest {
    @Test fun currentLineGoesToTheMiddle() {
        // Vista de 0 a 1000: el centro está en 500. Una línea de 60 px que empieza en 800 tiene su centro en 830.
        assertEquals(330, lyricCentreDelta(itemOffset = 800, itemSize = 60, viewportStart = 0, viewportEnd = 1000))
        // Ya centrada: no se mueve.
        assertEquals(0, lyricCentreDelta(itemOffset = 470, itemSize = 60, viewportStart = 0, viewportEnd = 1000))
        // Arriba del centro: se desplaza hacia atrás.
        assertEquals(-400, lyricCentreDelta(itemOffset = 70, itemSize = 60, viewportStart = 0, viewportEnd = 1000))
        // Con relleno al inicio de la vista (offsets negativos) también.
        assertEquals(80, lyricCentreDelta(itemOffset = 520, itemSize = 40, viewportStart = -40, viewportEnd = 960))
    }
}
