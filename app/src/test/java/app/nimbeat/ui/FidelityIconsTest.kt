package app.nimbeat.ui

import androidx.compose.ui.unit.dp
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** F2: los 44 vectores del prototipo salen del JSON y los 18 propios existen con el mismo viewBox. */
@RunWith(RobolectricTestRunner::class)
class FidelityIconsTest {
    private fun json(): JSONObject {
        val text = javaClass.getResourceAsStream("/fidelity/iconos.json")!!.use { it.readBytes().toString(Charsets.UTF_8) }
        return JSONObject(text)
    }

    @Test fun all44PrototypeIconsExist() {
        val icons = json().getJSONArray("icons")
        assertEquals(44, icons.length())
        assertEquals(44, FidelityIconVectors.byName.size)
        for (i in 0 until icons.length()) {
            val name = icons.getJSONObject(i).getString("name")
            val vector = FidelityIconVectors.byName[name]
            assertNotNull("Falta el icono $name", vector)
            assertEquals(24f, vector!!.viewportWidth)
            assertEquals(24f, vector.viewportHeight)
            assertEquals(24.dp, vector.defaultWidth)
            assertEquals(24.dp, vector.defaultHeight)
        }
    }

    @Test fun originalIconsUseTheSameLanguage() {
        val source = json().getJSONArray("appOnly")
        assertEquals(18, source.length())
        for (i in 0 until source.length()) {
            val appName = source.getJSONObject(i).getString("appIcon")
            assertTrue("Falta el icono propio $appName", FidelityAppIcons.byName.containsKey(appName))
        }
        assertEquals(18, FidelityAppIcons.byName.size)
        assertEquals(
            setOf("Settings", "Network", "Speaker", "RepeatOne", "Up", "Edit", "Sort", "Note", "Image", "Minus",
                "Share", "Unified", "HiRes", "DsdBars", "Disc", "Tidal", "Dice", "Stop"),
            FidelityAppIcons.byName.keys,
        )
        for ((name, vector) in FidelityAppIcons.byName) {
            assertEquals("$name: viewBox", 24f, vector.viewportWidth)
            assertEquals("$name: ancho", 24.dp, vector.defaultWidth)
            assertTrue("$name: debe tener caminos", vector.root.size > 0)
        }
        assertTrue(TransportIcons.Stop === FidelityAppIcons.stop)
        assertTrue(LineIcons.Home === FidelityIconVectors.home)
        assertTrue(TransportIcons.Play === FidelityIconVectors.play)
        assertTrue(HeartFilled === FidelityIconVectors.heartf)
    }
}
