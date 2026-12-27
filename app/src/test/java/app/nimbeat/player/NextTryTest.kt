package app.nimbeat.player

import app.nimbeat.library.dropbox.DropboxApiException
import app.nimbeat.library.net.NetAuthException
import app.nimbeat.library.server.ServerException
import app.nimbeat.library.tidal.TidalException
import app.nimbeat.player.OpenTrouble.Kind
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.FileNotFoundException
import java.io.IOException
import java.net.UnknownHostException

/** D-342: cada cuánto se reintenta la siguiente, y por qué no se abrió. */
@RunWith(RobolectricTestRunner::class)
class NextTryTest {
    private var now = 0L
    private val next = NextTry { now }
    private val network = OpenTrouble(Kind.NETWORK, "x")

    /** Los segundos en que se reintenta durante [seconds] de una canción que dura mucho, si siempre falla con [t]. */
    private fun tries(t: OpenTrouble, seconds: Int, length: Int = 100_000): List<Int> {
        now = 0; next.clear(); next.failed(t)
        return (1..seconds).filter { s -> now = s * 1000L; next.due((length - s).toDouble()).also { if (it) next.failed(t) } }
    }

    @Test fun theWaitGrows() {
        assertEquals(listOf(5, 15, 35, 75, 155, 315, 615, 915), tries(network, 1000))
        assertTrue("cuatro minutos: pocas veces", tries(network, 240).size <= 5)
    }

    @Test fun nearTheEndItLooksAgain() {
        val near = tries(network, 240, length = 240)
        assertTrue("$near", near.any { it in 220..240 })
        assertTrue("$near", near.zipWithNext().all { (a, b) -> b - a >= 10 || a < 10 })
    }

    @Test fun aBrokenFileIsNotAskedForever() = assertEquals(listOf(30), tries(OpenTrouble(Kind.SONG, "x"), 2000))

    @Test fun aServerThatAsksToWaitIsObeyed() {
        assertEquals(listOf(120, 240), tries(OpenTrouble(Kind.BUSY, "x", 120_000), 300, length = 130))
        now = 0; next.clear(); next.failed(OpenTrouble(Kind.BUSY, "x", 120_000))
        now = 119_000; assertTrue(next.mustWait())
        now = 120_000; assertFalse(next.mustWait())
        assertEquals(listOf(60, 180), tries(OpenTrouble(Kind.BUSY, "x"), 300))   // sin decir cuánto
        assertFalse(next.mustWait())
    }

    @Test fun afterSuccessThereIsNothingToRetry() {
        next.failed(network)
        next.clear()
        now = 1_000_000
        assertFalse(next.due(1.0) || next.mustWait())
    }

    @Test fun whoseFaultItIs() {
        fun kind(e: Throwable) = OpenTrouble.of(e, remote = true).kind
        assertEquals(Kind.NETWORK, kind(UnknownHostException("api.dropboxapi.com")))
        assertEquals(Kind.NETWORK, kind(IOException("la nube no respondió a tiempo")))
        assertEquals(Kind.NETWORK, kind(TidalException("Sin conexión con Tidal", offline = true)))
        assertEquals(Kind.NETWORK, kind(ServerException("x", 503)))
        assertEquals(Kind.SONG, kind(DropboxApiException(409, "path/not_found/")))
        assertEquals(Kind.SONG, kind(ServerException("x", 404)))
        assertEquals(Kind.SONG, kind(NetAuthException("Sin permiso")))
        assertEquals(Kind.SONG, kind(IOException("HTTP 404 al leer a.flac")))
        assertEquals(Kind.SONG, kind(TidalException("caducó", 401, expired = true)))
        assertEquals(Kind.SONG, kind(IOException("no se pudo abrir", FileNotFoundException("a.flac"))))
        assertEquals(OpenTrouble(Kind.BUSY, "x", 7000).waitMs, OpenTrouble.of(IOException("envuelto", ServerException("x", 429, 7000)), true).waitMs)
        assertEquals(Kind.BUSY, kind(DropboxApiException(429, "too_many_requests", 30_000)))
        assertEquals(Kind.BUSY, kind(TidalException("esperar", 429)))
        // En el teléfono no hay red a quien culpar.
        assertEquals(Kind.SONG, OpenTrouble.of(FileNotFoundException("a.flac"), remote = false).kind)
        fun engine(json: String, remote: Boolean) = OpenTrouble.of(JSONObject(json), remote).kind
        assertEquals(Kind.NETWORK, engine("""{"error":"x","reason":"read"}""", true))
        assertEquals(Kind.SONG, engine("""{"error":"x","reason":"read"}""", false))
        assertEquals(Kind.SONG, engine("""{"error":"Formato no reconocido"}""", true))
    }

    /** El motivo va al informe, que la persona comparte: sin claves ni cuentas. */
    @Test fun theReasonHasNoSecrets() {
        val text = OpenTrouble.of(IOException("falló", IOException(
            "GET https://ana:clave123@nas.casa:4533/rest/stream?id=9&u=ana&t=abcdef&s=999 Authorization: Bearer eyJhbGci.zzz " +
                "X-Plex-Token=QWERTY session_id: 55aa cuenta ana.perez@example.com smb://ana@nas/Musica token=\"tok\"")), true).why
        listOf("ana", "clave123", "abcdef", "eyJ", "QWERTY", "55aa", "perez", "tok\"", "stream", "Musica", "u=").forEach { assertFalse("$it en: $text", text.contains(it)) }
        assertTrue(text, text.contains("https://nas.casa:4533/…") && text.contains("IOException"))
    }
}
