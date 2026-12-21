package app.nimbeat.remote

import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.net.InetAddress
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** Fase 4 (D-124): servidor local, qué se le manda a cada equipo, la conversión a WAV/L16 y DLNA. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "es", application = android.app.Application::class)
class RemoteTest {
    // Los motivos de conversión salen de los recursos (en español, como los lee la prueba).
    @org.junit.Before fun res() { app.nimbeat.ui.UiText.res = org.robolectric.RuntimeEnvironment.getApplication().resources }

    private val http = OkHttpClient()
    private var server: MediaServer? = null
    private var mock: MockWebServer? = null

    @After fun tearDown() {
        server?.stop()
        mock?.shutdown()
    }

    // ------------------------------------------------------------ servidor local (4b)

    private fun startServer(): Pair<MediaServer, String> {
        val s = MediaServer(InetAddress.getLoopbackAddress()).also { server = it }
        val port = s.start()
        return s to "http://127.0.0.1:$port"
    }

    @Test fun serverServesWholeFileAndRanges() {
        val (s, base) = startServer()
        val bytes = ByteArray(200_000) { (it * 7).toByte() }
        val url = base + s.publish(MediaServer.Entry(BytesBody(bytes), "audio/flac"), "01 - Canción.flac")

        http.newCall(Request.Builder().url(url).build()).execute().use { r ->
            assertEquals(200, r.code)
            assertEquals("audio/flac", r.header("Content-Type"))
            assertEquals("bytes", r.header("Accept-Ranges"))
            assertEquals("*", r.header("Access-Control-Allow-Origin"))
            assertArrayEquals(bytes, r.body!!.bytes())
        }
        http.newCall(Request.Builder().url(url).header("Range", "bytes=1000-1999").build()).execute().use { r ->
            assertEquals(206, r.code)
            assertEquals("bytes 1000-1999/200000", r.header("Content-Range"))
            assertArrayEquals(bytes.copyOfRange(1000, 2000), r.body!!.bytes())
        }
        http.newCall(Request.Builder().url(url).header("Range", "bytes=199990-").build()).execute().use { r ->
            assertEquals(206, r.code)
            assertArrayEquals(bytes.copyOfRange(199990, 200000), r.body!!.bytes())
        }
        http.newCall(Request.Builder().url(url).header("Range", "bytes=-16").build()).execute().use { r ->
            assertEquals(206, r.code)
            assertArrayEquals(bytes.copyOfRange(200000 - 16, 200000), r.body!!.bytes())
        }
        http.newCall(Request.Builder().url(url).header("Range", "bytes=300000-").build()).execute().use { r ->
            assertEquals(416, r.code)
        }
        http.newCall(Request.Builder().url(url).head().header("getcontentFeatures.dlna.org", "1").build()).execute().use { r ->
            assertEquals(200, r.code)
            assertEquals("200000", r.header("Content-Length"))
            assertTrue(r.header("contentFeatures.dlna.org")!!.contains("DLNA.ORG_OP=01"))
        }
    }

    @Test fun serverOnlyServesPublishedPaths() {
        val (s, base) = startServer()
        val path = s.publish(MediaServer.Entry(BytesBody(ByteArray(10)), "audio/wav"), "x.wav")
        assertTrue(path.matches(Regex("/m/[0-9a-f]{24}/x\\.wav")))
        // Otra ruta, o la misma carpeta con otro nombre: nada.
        http.newCall(Request.Builder().url("$base/m/000000000000000000000000/x.wav").build()).execute().use { assertEquals(404, it.code) }
        http.newCall(Request.Builder().url("$base/").build()).execute().use { assertEquals(404, it.code) }
        http.newCall(Request.Builder().url(base + path.substringBeforeLast('/') + "/../../etc/passwd").build()).execute().use { assertEquals(404, it.code) }
        // Solo se guardan las últimas KEEP.
        val first = s.publish(MediaServer.Entry(BytesBody(ByteArray(1)), "audio/wav"), "a.wav")
        repeat(MediaServer.KEEP) { s.publish(MediaServer.Entry(BytesBody(ByteArray(1)), "audio/wav"), "b$it.wav") }
        http.newCall(Request.Builder().url(base + first).build()).execute().use { assertEquals(404, it.code) }
        s.unpublishAll()
        http.newCall(Request.Builder().url(base + path).build()).execute().use { assertEquals(404, it.code) }
    }

    @Test fun parseRange() {
        assertNull(MediaServer.parseRange(null, 100))
        assertEquals(0L to 99L, MediaServer.parseRange("bytes=0-", 100))
        assertEquals(10L to 99L, MediaServer.parseRange("bytes=10-500", 100))
        assertEquals(90L to 99L, MediaServer.parseRange("bytes=-10", 100))
        assertEquals(-1L to -1L, MediaServer.parseRange("bytes=100-", 100))
        assertEquals(-1L to -1L, MediaServer.parseRange("bytes=50-10", 100))
        assertNull(MediaServer.parseRange("items=0-1", 100))
    }

    // ------------------------------------------------------------ qué se manda a cada equipo

    private fun src(ext: String, codec: String, rate: Int, bits: Int, dsd: Boolean = false) =
        Formats.Source(ext, codec, dsd, rate, bits, 200.0, lossless = codec !in setOf("MP3", "AAC", "Opus", "Vorbis"))

    @Test fun castPlans() {
        assertEquals(Formats.Plan.Original("audio/flac"), Formats.plan(src("flac", "FLAC", 96_000, 24), Formats.CAST))
        assertEquals(Formats.Plan.Original("audio/flac"), Formats.plan(src("flac", "FLAC", 44_100, 16), Formats.CAST))
        assertEquals(Formats.Plan.Original("audio/mpeg"), Formats.plan(src("mp3", "MP3", 44_100, 16), Formats.CAST))
        assertEquals(Formats.Plan.Original("audio/mp4"), Formats.plan(src("m4a", "AAC", 44_100, 16), Formats.CAST))
        // 24/192: a PCM, como máximo 96 kHz.
        val hi = Formats.plan(src("flac", "FLAC", 192_000, 24), Formats.CAST) as Formats.Plan.Convert
        assertEquals(Formats.Container.WAV24, hi.container)
        assertTrue(hi.rates.all { it <= 96_000 } && 96_000 in hi.rates && 88_200 in hi.rates)
        assertTrue(hi.reason.contains("96 kHz"))
        // DSD, ALAC y APE no los acepta el receptor de Google.
        val dsd = Formats.plan(src("dsf", "DSF", 2_822_400, 1, dsd = true), Formats.CAST) as Formats.Plan.Convert
        assertEquals("el equipo no acepta DSD", dsd.reason)
        assertTrue(Formats.plan(src("m4a", "ALAC", 44_100, 16), Formats.CAST) is Formats.Plan.Convert)
        assertTrue(Formats.plan(src("ape", "APE", 44_100, 16), Formats.CAST) is Formats.Plan.Convert)
        // "Siempre PCM".
        val forced = Formats.plan(src("flac", "FLAC", 44_100, 16), Formats.CAST, forceConvert = "el ecualizador está activo") as Formats.Plan.Convert
        assertEquals(Formats.Container.WAV24, forced.container)
        assertEquals("el ecualizador está activo", forced.reason)
    }

    @Test fun dlnaPlansFollowProtocolInfo() {
        val sink = "http-get:*:audio/x-flac:*,http-get:*:audio/mpeg:DLNA.ORG_PN=MP3,http-get:*:audio/x-dsf:*," +
            "http-get:*:audio/wav:*,http-get:*:video/mp4:*,rtsp-rtp-udp:*:audio/L16:*,http-get:*:audio/L16;rate=44100;channels=2:DLNA.ORG_PN=LPCM"
        val caps = Formats.capsFromProtocolInfo(sink)
        assertTrue("audio/flac" in caps.mimes && "audio/dsf" in caps.mimes && "audio/wav" in caps.mimes)
        assertFalse("video/mp4" in caps.mimes)
        assertEquals(setOf(44_100), caps.l16Rates)
        // Lo que anuncia va tal cual, incluido DSD y 24/192.
        assertEquals(Formats.Plan.Original("audio/x-dsf"), Formats.plan(src("dsf", "DSF", 2_822_400, 1, dsd = true), caps))
        assertEquals(Formats.Plan.Original("audio/flac"), Formats.plan(src("flac", "FLAC", 192_000, 24), caps))
        // Un DFF no: a WAV.
        assertTrue(Formats.plan(src("dff", "DFF", 2_822_400, 1, dsd = true), caps) is Formats.Plan.Convert)

        // Un equipo que solo acepta L16 a 44,1 y 48 kHz.
        val l16 = Formats.capsFromProtocolInfo("http-get:*:audio/L16;rate=44100;channels=2:*,http-get:*:audio/L16;rate=48000;channels=2:*")
        val p = Formats.plan(src("flac", "FLAC", 96_000, 24), l16) as Formats.Plan.Convert
        assertEquals(Formats.Container.L16, p.container)
        assertArrayEquals(intArrayOf(44_100, 48_000), p.rates)
        assertEquals("audio/L16;rate=48000;channels=2", p.mime(48_000))

        // Sin lista de protocolos: WAV de 24 bit, que casi todos aceptan.
        assertEquals(Formats.Container.WAV24, (Formats.plan(src("ape", "APE", 44_100, 16), Formats.Caps(emptySet(), 384_000)) as Formats.Plan.Convert).container)
    }

    @Test fun mimeAliases() {
        assertEquals("audio/flac", Formats.normalize("audio/x-flac"))
        assertEquals("audio/wav", Formats.normalize("audio/x-wav"))
        assertEquals("audio/l16", Formats.normalize("audio/L16;rate=44100;channels=2"))
        assertEquals("audio/mpeg", Formats.normalize("AUDIO/MP3"))
        assertEquals("44,1 kHz", Formats.khz(44_100))
        assertEquals("96 kHz", Formats.khz(96_000))
    }

    // ------------------------------------------------------------ conversión a WAV / L16

    /** Un motor de mentira: entrega muestras de 16 bit estéreo, en trozos irregulares y con pausas (0 = todavía no). */
    private class FakePcm(private val data: ByteArray, startByte: Int, private val chunk: Int = 1000) : PcmStream {
        private var pos = startByte
        private var tick = 0
        var closed = false
        override fun read(buf: ByteArray, off: Int, len: Int): Int {
            if (pos >= data.size) return -1
            if (tick++ % 3 == 1) return 0
            val n = minOf(len, chunk, data.size - pos) / 4 * 4
            if (n == 0) return -1
            System.arraycopy(data, pos, buf, off, n)
            pos += n
            return n
        }
        override fun close() { closed = true }
    }

    private fun pcm16(frames: Int) = ByteArray(frames * 4) { (it * 13 + it / 7).toByte() }

    @Test fun convertedWavIsExactAndSeekable() {
        val frames = 30_000
        val data = pcm16(frames)
        val body = ConvertedBody(Formats.Container.WAV16, 44_100, 2, frames.toLong()) { f -> FakePcm(data, (f * 4).toInt()) }
        assertEquals(44L + frames * 4, body.length)

        val all = body.open(0).readBytes()
        assertEquals(body.length.toInt(), all.size)
        val h = ByteBuffer.wrap(all, 0, 44).order(ByteOrder.LITTLE_ENDIAN)
        assertEquals("RIFF", String(all, 0, 4)); assertEquals("WAVE", String(all, 8, 4)); assertEquals("data", String(all, 36, 4))
        assertEquals(44_100, h.getInt(24)); assertEquals(16, h.getShort(34).toInt()); assertEquals(frames * 4, h.getInt(40))
        assertArrayEquals(data, all.copyOfRange(44, all.size))

        // Desde la mitad de una muestra (un equipo que adelanta pide un byte cualquiera).
        val from = 44L + 4 * 1234 + 3
        assertArrayEquals(data.copyOfRange((from - 44).toInt(), data.size), body.open(from).readBytes())
        // Desde dentro de la cabecera.
        assertArrayEquals(all.copyOfRange(10, all.size), body.open(10).readBytes())
        // De a un byte: igual de exacto.
        val s = body.open(44)
        val firstBytes = ByteArray(9) { s.read().toByte() }
        assertArrayEquals(data.copyOfRange(0, 9), firstBytes)
        s.close()
    }

    @Test fun convertedPadsWhenEngineEndsEarly() {
        val data = pcm16(1000)
        val body = ConvertedBody(Formats.Container.WAV24, 48_000, 2, 1500) { FakePcm(ByteArray(0), 0) }
        val all = body.open(0).readBytes()
        assertEquals(44 + 1500 * 6, all.size)
        assertTrue(all.copyOfRange(44, all.size).all { it == 0.toByte() })
        // Y si entrega de más, se corta en el largo anunciado.
        val short = ConvertedBody(Formats.Container.WAV16, 44_100, 2, 500) { FakePcm(data, 0) }
        assertEquals(44 + 500 * 4, short.open(0).readBytes().size)
    }

    @Test fun l16IsBigEndianWithoutHeader() {
        val data = pcm16(2000)
        val body = ConvertedBody(Formats.Container.L16, 44_100, 2, 2000) { f -> FakePcm(data, (f * 4).toInt()) }
        assertEquals(2000L * 4, body.length)
        val out = body.open(0).readBytes()
        val swapped = data.copyOf().also { ConvertedBody.swap16(it, 0, it.size) }
        assertArrayEquals(swapped, out)
        assertEquals(data[0], out[1]); assertEquals(data[1], out[0])
        // Adelantar en L16 también queda alineado.
        assertArrayEquals(swapped.copyOfRange(4 * 700, swapped.size), body.open(4L * 700).readBytes())
    }

    @Test fun convertedOverHttp() {
        val (s, base) = startServer()
        val data = pcm16(50_000)
        val body = ConvertedBody(Formats.Container.WAV16, 44_100, 2, 50_000) { f -> FakePcm(data, (f * 4).toInt(), chunk = 4096) }
        val url = base + s.publish(MediaServer.Entry(body, "audio/wav"), "x.wav")
        http.newCall(Request.Builder().url(url).header("Range", "bytes=1000-").build()).execute().use { r ->
            assertEquals(206, r.code)
            assertArrayEquals(data.copyOfRange(1000 - 44, data.size), r.body!!.bytes())
        }
    }

    // ------------------------------------------------------------ DLNA (4d)

    @Test fun ssdpParse() {
        val h = Ssdp.parse("HTTP/1.1 200 OK\r\nCACHE-CONTROL: max-age=1800\r\nLOCATION: http://192.168.1.20:49152/description.xml\r\n" +
            "ST: urn:schemas-upnp-org:device:MediaRenderer:1\r\nUSN: uuid:abc::urn:schemas-upnp-org:device:MediaRenderer:1\r\n\r\n")!!
        assertEquals("http://192.168.1.20:49152/description.xml", h["location"])
        assertNull(Ssdp.parse("M-SEARCH * HTTP/1.1\r\nST: ssdp:all\r\n\r\n"))
        val req = Ssdp.searchRequest()
        assertTrue(req.startsWith("M-SEARCH * HTTP/1.1\r\n") && req.contains("MAN: \"ssdp:discover\"") && req.endsWith("\r\n\r\n"))
    }

    private val description = """<?xml version="1.0"?>
        <root xmlns="urn:schemas-upnp-org:device-1-0">
          <URLBase>http://192.168.1.20:49152/</URLBase>
          <device>
            <deviceType>urn:schemas-upnp-org:device:MediaServer:1</deviceType>
            <friendlyName>NAS</friendlyName>
            <UDN>uuid:server</UDN>
            <deviceList>
              <device>
                <deviceType>urn:schemas-upnp-org:device:MediaRenderer:1</deviceType>
                <friendlyName>Sala &amp; Comedor</friendlyName>
                <manufacturer>WiiM</manufacturer>
                <modelName>Pro</modelName>
                <UDN>uuid:renderer-1</UDN>
                <serviceList>
                  <service><serviceType>urn:schemas-upnp-org:service:AVTransport:1</serviceType><SCPDURL>/av.xml</SCPDURL><controlURL>ctl/av</controlURL></service>
                  <service><serviceType>urn:schemas-upnp-org:service:RenderingControl:1</serviceType><SCPDURL>/rc.xml</SCPDURL><controlURL>ctl/rc</controlURL></service>
                  <service><serviceType>urn:schemas-upnp-org:service:ConnectionManager:1</serviceType><SCPDURL>/cm.xml</SCPDURL><controlURL>ctl/cm</controlURL></service>
                </serviceList>
              </device>
            </deviceList>
          </device>
        </root>"""

    @Test fun descriptionFindsTheRenderer() {
        val d = DlnaDescription.parse(description, "http://192.168.1.20:49152/description.xml")!!
        assertEquals("Sala & Comedor", d.name)
        assertEquals("uuid:renderer-1", d.udn)
        assertEquals("http://192.168.1.20:49152/ctl/av", d.avTransport!!.controlUrl)
        assertEquals("http://192.168.1.20:49152/rc.xml", d.renderingControl!!.scpdUrl)
        assertEquals("urn:schemas-upnp-org:service:AVTransport:1", d.avTransport!!.type)
        val dev = DlnaRenderer.deviceOf(d)
        assertEquals("dlna:uuid:renderer-1", dev.id)
        assertEquals("WiiM Pro", dev.model)
        // Sin AVTransport no es un reproductor; con DOCTYPE no se lee (sin entidades externas).
        assertNull(DlnaDescription.parse(description.replace(":AVTransport:", ":Other:"), "http://x/"))
        assertNull(DlnaDescription.parse("<?xml version=\"1.0\"?><!DOCTYPE r [<!ENTITY x SYSTEM \"file:///etc/passwd\">]><root>&x;</root>", "http://x/"))
    }

    @Test fun soapFaultsAndResponses() {
        val ok = """<s:Envelope xmlns:s="http://schemas.xmlsoap.org/soap/envelope/"><s:Body>
            <u:GetTransportInfoResponse xmlns:u="urn:schemas-upnp-org:service:AVTransport:1">
            <CurrentTransportState>PLAYING</CurrentTransportState><CurrentTransportStatus>OK</CurrentTransportStatus>
            </u:GetTransportInfoResponse></s:Body></s:Envelope>"""
        assertEquals("PLAYING", Soap.parseResponse(ok, "GetTransportInfo")["CurrentTransportState"])
        val fault = """<s:Envelope xmlns:s="http://schemas.xmlsoap.org/soap/envelope/"><s:Body><s:Fault><faultcode>s:Client</faultcode>
            <detail><UPnPError xmlns="urn:schemas-upnp-org:control-1-0"><errorCode>714</errorCode><errorDescription>Illegal MIME-type</errorDescription></UPnPError></detail>
            </s:Fault></s:Body></s:Envelope>"""
        try { Soap.parseResponse(fault, "SetAVTransportURI"); fail() } catch (e: RemoteException) {
            assertTrue(e.message!!.contains("714") && e.message!!.contains("Illegal MIME-type"))
        }
        val env = Soap.envelope("urn:schemas-upnp-org:service:AVTransport:1", "Seek", listOf("InstanceID" to "0", "Target" to "<&>"))
        assertTrue(env.contains("<u:Seek xmlns:u=\"urn:schemas-upnp-org:service:AVTransport:1\">") && env.contains("<Target>&lt;&amp;&gt;</Target>"))
    }

    @Test fun clockAndDidl() {
        assertEquals("0:03:05", DlnaRenderer.clock(185.7))
        assertEquals("1:00:00", DlnaRenderer.clock(3600.0))
        assertEquals(185.5, DlnaRenderer.seconds("0:03:05.500"), 0.001)
        assertEquals(0.0, DlnaRenderer.seconds("NOT_IMPLEMENTED"), 0.0)
        val item = RemoteItem(7, "http://10.0.0.2:1234/m/ab/x.flac?a=1&b=2", "audio/flac", "Té & <café>", "Cerati", null, null, 61.0,
            RemoteItem.Delivery.Original)
        val didl = DlnaRenderer.didl(item)
        assertTrue(didl.contains("<dc:title>Té &amp; &lt;café&gt;</dc:title>"))
        assertTrue(didl.contains("x.flac?a=1&amp;b=2</res>"))
        assertTrue(didl.contains("protocolInfo=\"http-get:*:audio/flac:DLNA.ORG_OP=01"))
        assertTrue(didl.contains("duration=\"0:01:01.000\""))
        assertNotNull(Xml.parse(didl))
    }

    /** Un reproductor DLNA de mentira: anota cada acción y responde como un WiiM. */
    private class FakeRenderer(private val nextInScpd: Boolean) : Dispatcher() {
        val actions = mutableListOf<Pair<String, String>>()
        var state = "STOPPED"
        override fun dispatch(request: RecordedRequest): MockResponse {
            val path = request.path ?: ""
            if (request.method == "GET") return when (path) {
                "/description.xml" -> MockResponse().setBody(DESCRIPTION)
                "/av.xml" -> MockResponse().setBody("<scpd><actionList><action><name>SetAVTransportURI</name></action>" +
                    (if (nextInScpd) "<action><name>SetNextAVTransportURI</name></action>" else "") + "</actionList></scpd>")
                else -> MockResponse().setResponseCode(404)
            }
            val action = request.getHeader("SOAPACTION")!!.trim('"').substringAfter('#')
            val body = request.body.readUtf8()
            actions += action to body
            val reply = when (action) {
                "GetProtocolInfo" -> "<Source></Source><Sink>http-get:*:audio/flac:*,http-get:*:audio/wav:*</Sink>"
                "Play" -> { state = "PLAYING"; "" }
                "Pause" -> { state = "PAUSED_PLAYBACK"; "" }
                "Stop" -> { state = "STOPPED"; "" }
                "GetTransportInfo" -> "<CurrentTransportState>$state</CurrentTransportState><CurrentTransportStatus>OK</CurrentTransportStatus><CurrentSpeed>1</CurrentSpeed>"
                "GetPositionInfo" -> "<Track>1</Track><TrackDuration>0:04:00</TrackDuration><TrackURI>http://phone/m/1/a.flac</TrackURI><RelTime>0:01:30</RelTime>"
                "GetVolume" -> "<CurrentVolume>35</CurrentVolume>"
                "SetAVTransportURI" -> if (body.contains("bad.dsf")) return MockResponse().setResponseCode(500).setBody(FAULT) else ""
                else -> ""
            }
            return MockResponse().setBody("<s:Envelope xmlns:s=\"http://schemas.xmlsoap.org/soap/envelope/\"><s:Body>" +
                "<u:${action}Response xmlns:u=\"urn:x\">$reply</u:${action}Response></s:Body></s:Envelope>")
        }

        companion object {
            const val FAULT = "<s:Envelope xmlns:s=\"http://schemas.xmlsoap.org/soap/envelope/\"><s:Body><s:Fault><detail><UPnPError>" +
                "<errorCode>714</errorCode><errorDescription>Illegal MIME-type</errorDescription></UPnPError></detail></s:Fault></s:Body></s:Envelope>"
            val DESCRIPTION = """<root xmlns="urn:schemas-upnp-org:device-1-0"><device>
                <deviceType>urn:schemas-upnp-org:device:MediaRenderer:1</deviceType><friendlyName>Living</friendlyName><UDN>uuid:r</UDN>
                <serviceList>
                <service><serviceType>urn:schemas-upnp-org:service:AVTransport:1</serviceType><SCPDURL>/av.xml</SCPDURL><controlURL>/ctl/av</controlURL></service>
                <service><serviceType>urn:schemas-upnp-org:service:RenderingControl:1</serviceType><SCPDURL>/rc.xml</SCPDURL><controlURL>/ctl/rc</controlURL></service>
                <service><serviceType>urn:schemas-upnp-org:service:ConnectionManager:1</serviceType><SCPDURL>/cm.xml</SCPDURL><controlURL>/ctl/cm</controlURL></service>
                </serviceList></device></root>"""
        }
    }

    private fun item(url: String) = RemoteItem(1, url, "audio/flac", "Canción", "Artista", "Álbum", null, 240.0, RemoteItem.Delivery.Original)

    @Test fun dlnaRendererTalksUpnp() = runBlocking {
        val fake = FakeRenderer(nextInScpd = true)
        val m = MockWebServer().also { mock = it; it.dispatcher = fake; it.start() }
        val r = DlnaRenderer.connect(http, m.url("/description.xml").toString())
        assertEquals("Living", r.device.name)
        assertTrue(r.supportsNext)
        assertTrue(r.hasVolume)
        assertEquals(setOf("audio/flac", "audio/wav"), r.caps.mimes)

        r.load(item("http://phone/m/1/a.flac"), at = 30.0)
        val names = fake.actions.map { it.first }
        assertEquals(listOf("GetProtocolInfo", "Stop", "SetAVTransportURI", "Play", "Seek"), names)
        val set = fake.actions.first { it.first == "SetAVTransportURI" }.second
        assertTrue(set.contains("<CurrentURI>http://phone/m/1/a.flac</CurrentURI>"))
        assertTrue(set.contains("&lt;DIDL-Lite"))   // los metadatos van escapados dentro del SOAP
        assertTrue(fake.actions.last().second.contains("<Target>0:00:30</Target>"))

        r.setNext(item("http://phone/m/2/b.flac"))
        assertTrue(fake.actions.last().first == "SetNextAVTransportURI" && fake.actions.last().second.contains("b.flac"))

        val st = r.status()
        assertEquals(RemoteState.PLAYING, st.state)
        assertEquals(90.0, st.position, 0.01)
        assertEquals(240.0, st.duration, 0.01)
        assertEquals("http://phone/m/1/a.flac", st.currentUrl)
        assertEquals(0.35f, st.volume!!, 0.001f)

        r.pause()
        assertEquals(RemoteState.PAUSED, r.status().state)
        r.setVolume(0.5f)
        assertTrue(fake.actions.last { it.first == "SetVolume" }.second.contains("<DesiredVolume>50</DesiredVolume>"))

        try { r.load(item("http://phone/m/3/bad.dsf"), 0.0); fail() } catch (e: RemoteException) {
            assertTrue(e.message!!.contains("714"))
        }
    }

    @Test fun dlnaWithoutNextSkipsIt() = runBlocking {
        val fake = FakeRenderer(nextInScpd = false)
        val m = MockWebServer().also { mock = it; it.dispatcher = fake; it.start() }
        val r = DlnaRenderer.connect(http, m.url("/description.xml").toString())
        assertFalse(r.supportsNext)
        r.setNext(item("http://phone/m/2/b.flac"))
        assertTrue(fake.actions.none { it.first == "SetNextAVTransportURI" })
    }
}
