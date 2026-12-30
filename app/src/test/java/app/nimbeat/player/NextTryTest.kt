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

    /** Lo que mandan los servidores y las librerías en la vida real: sin la persona ni sus claves, y con lo que sirve para saber qué pasó. */
    @Test fun whatServersSayIsCleanedToo() {
        // texto, lo que no puede quedar, lo que tiene que quedar
        listOf(
            Triple("""El servidor no entregó el archivo: {"token":"abc123","user":"juan"}""", "abc123 juan", "El servidor no entregó el archivo"),
            Triple("""{"accessToken" : "abc123", "Name":"x"} HTTP 500""", "abc123", "HTTP 500"),
            Triple("""{'api_key':'abc123',"password":"mi clave larga""", "abc123 clave larga", "password"),
            Triple("""{"refresh_token":"abc123","username":"juan","email":"x","expires":5}""", "abc123 juan", "expires"),
            Triple("smb://juan:p@ss123@nas/Musica/a.flac", "juan ss123 Musica", "smb://nas/…"),
            Triple("smb://juan:p@s@s/1@nas:445/Musica/Juan Perez/a.flac: refused", "juan p@s s/1 Musica Perez", "smb://…/… refused"),
            Triple("smb://juan:clave/1@nas:445/Musica/a.flac", "juan clave Musica", "smb://nas:445/…"),
            Triple("https://nas/dav/files/juan@example.com/a.flac: HTTP 404", "juan example", "https://nas/… HTTP 404"),
            Triple("Se cortó la conexión SMB: Authentication failed for 'juan' using AuthenticationContext", "juan", "Se cortó Authentication failed using"),
            Triple("""Login failed for user "juan perez" (530)""", "juan perez", "Login failed 530"),
            Triple("FTP 530 Login incorrect for user juan", "juan", "530 Login incorrect"),
            Triple("530 User juan cannot log in.", "juan", "530 cannot log in"),
            Triple("Auth fail for juan@nas", "juan", "Auth fail"),
            Triple("/storage/emulated/0/Music/Juan Perez/a.flac: open failed: ENOENT (No such file or directory)", "Juan Perez emulated", ".flac open failed: ENOENT (No such file or directory)"),
            Triple("file:///storage/emulated/0/Juan/a.flac", "Juan", "file:/…"),
            Triple("STATUS_OBJECT_NAME_NOT_FOUND (0xc0000034): Create failed for \\\\nas\\Musica\\Juan Perez\\a.flac", "Juan Perez Musica", "STATUS_OBJECT_NAME_NOT_FOUND 0xc0000034 Create failed nas"),
            Triple("HTTP 404 al leer Juan/Discos de Ana/a.flac", "Juan Ana", "HTTP 404 al leer"),
            Triple("Unexpected url: /rest/stream?id=1&u=juan&t=abc123&s=xyz", "juan abc123 xyz", "Unexpected url"),
            Triple("Unexpected query ?u=juan&t=abc123&s=xyz HTTP 400", "juan abc123 xyz", "Unexpected query HTTP 400"),
            Triple("u=juan&t=abc123&s=xyz", "juan abc123 xyz", ""),
            Triple("GET /remote.php/dav/files/juan/Musica/a.flac HTTP 507", "juan Musica", "GET HTTP 507"),
            Triple("""Authorization: MediaBrowser Client="Nimbeat", Token="abc123"""", "abc123", "Authorization"),
            Triple("X-Emby-Token: abc123 p=enc:616263", "abc123 616263", "X-Emby-Token"),
        ).forEach { (from, gone, stays) ->
            val text = OpenTrouble.clean(from)
            gone.split(' ').forEach { assertFalse("«$it» en: $text  (de: $from)", text.contains(it)) }
            stays.split(' ').forEach { assertTrue("falta «$it» en: $text  (de: $from)", text.contains(it)) }
        }
        // Lo que no lleva nada de nadie queda igual.
        listOf(
            "DropboxAuthException: api HTTP 401 en files/download", "Dropbox HTTP 409: path/not_found/", "Usuario o clave no válidos (530)",
            "Invalid user or password (HTTP 401)", "NetAuthException: Sin permiso: STATUS_ACCESS_DENIED (0xc0000022)",
            "UnknownHostException: Unable to resolve host api.dropboxapi.com", "la nube cortó el archivo en 262144 de 8000000",
            "SocketTimeoutException: failed to connect to nas.casa port 4533 after 10000ms", "DAC USB: No such device (paso envío, código 19)",
            "La canción no se abrió (24 bit / 96 kHz)", "Pausa: la notificación", "HTTP 429",
        ).forEach { assertEquals(it, OpenTrouble.clean(it)) }
    }

    /** Una dirección firmada de la nube puede medir miles de caracteres: no puede cerrar la app al anotar el fallo. */
    @Test fun hugeMessagesAreCleanedToo() {
        listOf("a", "a b/", "%2F", "Zm9v/YmFy+", "k=v&", "{\"k\":\"v\"},").forEach { piece ->
            listOf("https://nas.casa/", "smb://nas.casa/", "/storage/", "Discos/", "\\\\nas.casa\\", "").forEach { start ->
                val text = OpenTrouble.clean("IOException: " + start + "secreto/" + piece.repeat(40_000 / piece.length) + ".flac HTTP 409")
                assertTrue("$start$piece: $text", text.startsWith("IOException: ") && text.length <= 300)
                assertFalse("$start$piece: $text", "secreto" in text && start.isNotEmpty())
                if ("://" in start && '"' !in piece) assertTrue("queda el servidor: $text", "nas.casa" in text)
            }
        }
    }

    /** El recorte cae en cualquier punto del mensaje: no deja a la vista media clave, medio nombre ni media ruta. */
    @Test fun theCutNeverLeavesHalfASecret() = listOf(
        "http://zorzal:quilmo@nas.casa/disco" to "zorzal quilmo", "https://nas.casa/quilmo?t=zorzal" to "quilmo zorzal", "http://zorzal:1234567@nas.casa/x" to "zorzal 1234567",
        "Bearer quilmozorzal99" to "quilmo", "{\"access_token\": \"quilmo zorzal\"}" to "quilmo zorzal", "password=quilmozorzal" to "quilmo",
        "zorzal.quilmo@correo.cl no existe" to "zorzal quilmo", "for user \"zorzal quilmo\" (530)" to "zorzal quilmo", "del usuario zorzal: no" to "zorzal",
        "open failed: /storage/Fiesta de zorzal con quilmo/x.flac" to "zorzal quilmo", "\\\\nas\\Fiesta de zorzal\\quilmo.flac" to "zorzal quilmo",
        "No existe Fiesta zorzal/quilmo.flac" to "quilmo",
    ).forEach { (message, secrets) ->
        val filler = "nada ni nadie aca ".repeat(200)
        for (at in 0..message.length) {
            val before = filler.take(OpenTrouble.MOST - at - 1) + " "
            // Lo que se muestra se corta en 300: se mira todo lo que quedó.
            val text = OpenTrouble.scrub(before + message + " " + filler)
            for (s in secrets.split(' ')) assertFalse("corte en $at de «$message»: …${text.takeLast(150)}", s.take(3) in text)
        }
        assertTrue(OpenTrouble.clean("DropboxApiException: " + filler + message).let { it.startsWith("DropboxApiException: nada ni") && it.length <= 300 })
    }
}
