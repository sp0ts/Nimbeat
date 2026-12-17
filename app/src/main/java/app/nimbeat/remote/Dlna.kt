package app.nimbeat.remote

import app.nimbeat.R
import app.nimbeat.ui.str

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.w3c.dom.Element
import org.w3c.dom.Node
import java.io.IOException
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.SocketTimeoutException
import java.net.URL
import javax.xml.parsers.DocumentBuilderFactory

/**
 * UPnP/DLNA propio (fase 4d, D-124): Nimbeat es el punto de control. Busca los equipos con SSDP, lee su descripción,
 * les pregunta qué formatos aceptan (ConnectionManager) y los maneja con AVTransport y RenderingControl. Si el equipo
 * acepta SetNextAVTransportURI, la siguiente canción se le entrega por adelantado (gapless si el equipo lo cumple).
 */
object Ssdp {
    const val ADDRESS = "239.255.255.250"
    const val PORT = 1900
    const val RENDERER = "urn:schemas-upnp-org:device:MediaRenderer:1"

    fun searchRequest(st: String = RENDERER, mx: Int = 2): String =
        "M-SEARCH * HTTP/1.1\r\nHOST: $ADDRESS:$PORT\r\nMAN: \"ssdp:discover\"\r\nMX: $mx\r\nST: $st\r\n" +
            "USER-AGENT: Android/1 UPnP/1.1 Nimbeat/1\r\n\r\n"

    /** Las cabeceras de una respuesta o anuncio (en minúsculas); null si no es SSDP. */
    fun parse(packet: String): Map<String, String>? {
        val lines = packet.split("\r\n", "\n")
        val first = lines.firstOrNull()?.trim() ?: return null
        if (!first.startsWith("HTTP/1.1 200", true) && !first.startsWith("NOTIFY", true)) return null
        return lines.drop(1).mapNotNull { l ->
            val i = l.indexOf(':')
            if (i <= 0) null else l.substring(0, i).trim().lowercase() to l.substring(i + 1).trim()
        }.toMap()
    }

    /**
     * Pregunta en la red por reproductores y llama a [found] con cada LOCATION (sin repetir). Envía la búsqueda tres
     * veces (UDP puede perder paquetes) y escucha [timeoutMs].
     */
    suspend fun search(local: InetAddress?, timeoutMs: Long = 4000, found: (location: String, headers: Map<String, String>) -> Unit) =
        withContext(Dispatchers.IO) {
            val seen = HashSet<String>()
            DatagramSocket(null).use { sock ->
                sock.reuseAddress = true
                sock.bind(InetSocketAddress(local, 0))
                sock.soTimeout = 300
                val group = InetAddress.getByName(ADDRESS)
                val deadline = System.currentTimeMillis() + timeoutMs
                var sent = 0
                var nextSend = 0L
                val buf = ByteArray(4096)
                while (System.currentTimeMillis() < deadline) {
                    val now = System.currentTimeMillis()
                    if (sent < 3 && now >= nextSend) {
                        for (st in listOf(RENDERER, "urn:schemas-upnp-org:service:AVTransport:1")) {
                            val req = searchRequest(st).toByteArray()
                            runCatching { sock.send(DatagramPacket(req, req.size, group, PORT)) }
                        }
                        sent++
                        nextSend = now + 800
                    }
                    val p = DatagramPacket(buf, buf.size)
                    try { sock.receive(p) } catch (_: SocketTimeoutException) { continue } catch (_: IOException) { break }
                    val h = parse(String(p.data, 0, p.length, Charsets.UTF_8)) ?: continue
                    val loc = h["location"] ?: continue
                    if (seen.add(loc)) found(loc, h)
                }
            }
        }
}

/** La descripción de un equipo DLNA: nombre y los servicios que interesan. */
data class DlnaDescription(
    val location: String, val udn: String, val name: String, val manufacturer: String, val model: String,
    val services: Map<String, Service>,
) {
    data class Service(val type: String, val controlUrl: String, val scpdUrl: String)

    val avTransport: Service? get() = services["AVTransport"]
    val renderingControl: Service? get() = services["RenderingControl"]
    val connectionManager: Service? get() = services["ConnectionManager"]

    companion object {
        /** Lee el XML de descripción. Busca el dispositivo (o subdispositivo) que tenga AVTransport. */
        fun parse(xml: String, location: String): DlnaDescription? {
            val doc = Xml.parse(xml) ?: return null
            val root = doc.documentElement
            val base = Xml.child(root, "URLBase")?.textContent?.trim()?.takeIf { it.isNotEmpty() } ?: location
            val devices = Xml.descendants(root, "device")
            val dev = devices.firstOrNull { d -> serviceList(d).any { it.first.contains(":AVTransport:") } } ?: return null
            val services = serviceList(dev).associate { (type, ctrl, scpd) ->
                val short = type.substringAfter(":service:").substringBefore(':')
                short to Service(type, resolve(base, ctrl), resolve(base, scpd))
            }
            fun text(n: String) = Xml.child(dev, n)?.textContent?.trim() ?: ""
            return DlnaDescription(location, text("UDN"), text("friendlyName").ifEmpty { str(R.string.rm_dlna_device) }, text("manufacturer"),
                text("modelName"), services)
        }

        private fun serviceList(device: Element): List<Triple<String, String, String>> {
            val list = Xml.child(device, "serviceList") ?: return emptyList()
            return Xml.children(list, "service").map { s ->
                Triple(Xml.child(s, "serviceType")?.textContent?.trim() ?: "",
                    Xml.child(s, "controlURL")?.textContent?.trim() ?: "",
                    Xml.child(s, "SCPDURL")?.textContent?.trim() ?: "")
            }
        }

        fun resolve(base: String, path: String): String = runCatching { URL(URL(base), path).toString() }.getOrDefault(path)
    }
}

/** Mensajes SOAP de UPnP. */
object Soap {
    fun envelope(serviceType: String, action: String, args: List<Pair<String, String>>): String = buildString {
        append("<?xml version=\"1.0\" encoding=\"utf-8\"?>")
        append("<s:Envelope xmlns:s=\"http://schemas.xmlsoap.org/soap/envelope/\" s:encodingStyle=\"http://schemas.xmlsoap.org/soap/encoding/\">")
        append("<s:Body><u:$action xmlns:u=\"$serviceType\">")
        for ((k, v) in args) append("<$k>").append(Xml.escape(v)).append("</$k>")
        append("</u:$action></s:Body></s:Envelope>")
    }

    /** Los valores de la respuesta (los hijos de <ActionResponse>). Lanza [RemoteException] si es un error UPnP. */
    fun parseResponse(xml: String, action: String): Map<String, String> {
        val doc = Xml.parse(xml) ?: throw RemoteException(str(R.string.rm_not_xml))
        Xml.descendants(doc.documentElement, "Fault").firstOrNull()?.let { f ->
            val code = Xml.descendants(f, "errorCode").firstOrNull()?.textContent?.trim()
            val desc = Xml.descendants(f, "errorDescription").firstOrNull()?.textContent?.trim()
            throw RemoteException(str(R.string.rm_refused, action) + (code?.let { " (error $it${desc?.let { d -> ": $d" } ?: ""})" } ?: ""))
        }
        val resp = Xml.descendants(doc.documentElement, "${action}Response").firstOrNull() ?: return emptyMap()
        return Xml.elements(resp).associate { it.localNameOrName() to it.textContent }
    }

    private fun Element.localNameOrName() = localName ?: nodeName.substringAfter(':')
}

/** Ayudas de XML sin depender de prefijos de espacios de nombres. */
internal object Xml {
    fun parse(xml: String): org.w3c.dom.Document? = runCatching {
        val f = DocumentBuilderFactory.newInstance().apply { isNamespaceAware = true }
        // Sin entidades externas: lo que manda un equipo de la red no debe poder leer archivos del teléfono.
        runCatching { f.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true) }
        runCatching { f.isExpandEntityReferences = false }
        f.newDocumentBuilder().parse(xml.trim().byteInputStream(Charsets.UTF_8))
    }.getOrNull()

    private fun name(n: Node) = n.localName ?: n.nodeName.substringAfter(':')

    fun elements(e: Element): List<Element> = (0 until e.childNodes.length).map { e.childNodes.item(it) }.filterIsInstance<Element>()
    fun children(e: Element, local: String) = elements(e).filter { name(it) == local }
    fun child(e: Element, local: String): Element? = children(e, local).firstOrNull()
    fun descendants(e: Element, local: String): List<Element> {
        val out = ArrayList<Element>()
        fun walk(x: Element) { for (c in elements(x)) { if (name(c) == local) out += c; walk(c) } }
        if (name(e) == local) out += e
        walk(e)
        return out
    }

    fun escape(s: String): String = buildString {
        for (c in s) when (c) {
            '&' -> append("&amp;"); '<' -> append("&lt;"); '>' -> append("&gt;"); '"' -> append("&quot;"); '\'' -> append("&apos;")
            else -> append(c)
        }
    }
}

/** Un equipo DLNA ya conectado. */
class DlnaRenderer(
    val description: DlnaDescription,
    private val http: OkHttpClient,
    override val caps: Formats.Caps,
    override val supportsNext: Boolean,
) : Renderer {
    override val device = deviceOf(description)
    override val hasVolume: Boolean get() = description.renderingControl != null
    private var currentUrl: String? = null

    override suspend fun load(item: RemoteItem, at: Double) {
        runCatching { action(av(), "Stop", emptyList()) }   // algunos equipos no aceptan una dirección nueva mientras suenan
        action(av(), "SetAVTransportURI", listOf("CurrentURI" to item.url, "CurrentURIMetaData" to didl(item)))
        currentUrl = item.url
        action(av(), "Play", listOf("Speed" to "1"))
        if (at > 1.0) runCatching { seek(at) }
    }

    override suspend fun setNext(item: RemoteItem?) {
        if (!supportsNext) return
        // Sin siguiente: una dirección vacía. Algunos equipos no lo aceptan; da igual, se detendrán al terminar.
        runCatching { action(av(), "SetNextAVTransportURI", listOf("NextURI" to (item?.url ?: ""), "NextURIMetaData" to (item?.let(::didl) ?: ""))) }
            .onFailure { if (item != null) throw it }
    }

    override suspend fun play() { action(av(), "Play", listOf("Speed" to "1")) }
    override suspend fun pause() { action(av(), "Pause", emptyList()) }
    override suspend fun stop() { action(av(), "Stop", emptyList()) }
    override suspend fun seek(seconds: Double) { action(av(), "Seek", listOf("Unit" to "REL_TIME", "Target" to clock(seconds))) }

    override suspend fun setVolume(v: Float) {
        val rc = description.renderingControl ?: return
        action(rc, "SetVolume", listOf("Channel" to "Master", "DesiredVolume" to Math.round(v.coerceIn(0f, 1f) * 100).toString()))
    }

    override suspend fun status(): RemoteStatus {
        val t = action(av(), "GetTransportInfo", emptyList())
        val p = runCatching { action(av(), "GetPositionInfo", emptyList()) }.getOrDefault(emptyMap())
        val vol = description.renderingControl?.let { rc ->
            runCatching { action(rc, "GetVolume", listOf("Channel" to "Master"))["CurrentVolume"]?.trim()?.toIntOrNull() }.getOrNull()
        }
        val state = when (t["CurrentTransportState"]?.trim()?.uppercase()) {
            "PLAYING" -> RemoteState.PLAYING
            "PAUSED_PLAYBACK", "PAUSED_RECORDING" -> RemoteState.PAUSED
            "TRANSITIONING" -> RemoteState.BUFFERING
            "STOPPED" -> RemoteState.STOPPED
            "NO_MEDIA_PRESENT" -> RemoteState.NO_MEDIA
            else -> RemoteState.BUFFERING
        }
        val status = t["CurrentTransportStatus"]?.trim()
        val url = p["TrackURI"]?.trim()?.takeIf { it.isNotEmpty() && it != "NOT_IMPLEMENTED" }
        return RemoteStatus(
            state = if (status == "ERROR_OCCURRED") RemoteState.ERROR else state,
            position = seconds(p["RelTime"]), duration = seconds(p["TrackDuration"]),
            currentUrl = url, volume = vol?.let { it / 100f },
            error = if (status == "ERROR_OCCURRED") str(R.string.rm_play_failed) else null,
        )
    }

    override fun release() {}

    private fun av() = description.avTransport ?: throw RemoteException(str(R.string.rm_no_avt))

    private suspend fun action(s: DlnaDescription.Service, name: String, args: List<Pair<String, String>>): Map<String, String> =
        call(http, s, name, listOf("InstanceID" to "0") + args)

    companion object {
        fun deviceOf(d: DlnaDescription) = RemoteDevice("dlna:" + d.udn.ifEmpty { d.location }, d.name, RemoteDevice.Kind.DLNA,
            listOf(d.manufacturer, d.model).filter { it.isNotBlank() }.distinct().joinToString(" "))

        suspend fun call(http: OkHttpClient, s: DlnaDescription.Service, name: String, args: List<Pair<String, String>>): Map<String, String> =
            withContext(Dispatchers.IO) {
                val body = Soap.envelope(s.type, name, args).toRequestBody("text/xml; charset=\"utf-8\"".toMediaType())
                val req = Request.Builder().url(s.controlUrl).post(body).header("SOAPACTION", "\"${s.type}#$name\"").build()
                try {
                    http.newCall(req).execute().use { r ->
                        val text = r.body?.string() ?: ""
                        if (!r.isSuccessful && !text.contains("Fault")) throw RemoteException(str(R.string.rm_answered_to, r.code, name))
                        Soap.parseResponse(text, name)
                    }
                } catch (e: IOException) {
                    throw RemoteException(str(R.string.rm_cant_talk, e.message ?: str(R.string.rm_no_response)))
                }
            }

        /** Lee la descripción, los formatos que acepta y si sabe recibir la siguiente canción. */
        suspend fun connect(http: OkHttpClient, location: String): DlnaRenderer = withContext(Dispatchers.IO) {
            val xml = get(http, location)
            val d = DlnaDescription.parse(xml, location) ?: throw RemoteException(str(R.string.rm_not_dlna))
            val cm = d.connectionManager
            val caps = cm?.let { runCatching { call(http, it, "GetProtocolInfo", emptyList())["Sink"] }.getOrNull() }
                ?.let(Formats::capsFromProtocolInfo) ?: Formats.Caps(emptySet(), 384_000)
            val next = d.avTransport?.let { s ->
                runCatching { get(http, s.scpdUrl).contains("SetNextAVTransportURI") }.getOrDefault(false)
            } ?: false
            DlnaRenderer(d, http, caps, next)
        }

        suspend fun describe(http: OkHttpClient, location: String): DlnaDescription? = withContext(Dispatchers.IO) {
            runCatching { DlnaDescription.parse(get(http, location), location) }.getOrNull()
        }

        private fun get(http: OkHttpClient, url: String): String = try {
            http.newCall(Request.Builder().url(url).build()).execute().use { r ->
                if (!r.isSuccessful) throw RemoteException(str(R.string.rm_answered, r.code))
                r.body?.string() ?: ""
            }
        } catch (e: IOException) {
            throw RemoteException(str(R.string.rm_cant_read_desc, e.message ?: str(R.string.rm_no_response)))
        }

        /** Metadatos DIDL-Lite: título, artista, álbum, portada y el recurso con su formato. */
        fun didl(item: RemoteItem): String = buildString {
            append("<DIDL-Lite xmlns=\"urn:schemas-upnp-org:metadata-1-0/DIDL-Lite/\" xmlns:dc=\"http://purl.org/dc/elements/1.1/\" ")
            append("xmlns:upnp=\"urn:schemas-upnp-org:metadata-1-0/upnp/\">")
            append("<item id=\"${item.key}\" parentID=\"0\" restricted=\"1\">")
            append("<dc:title>").append(Xml.escape(item.title)).append("</dc:title>")
            item.artist?.let { append("<upnp:artist>").append(Xml.escape(it)).append("</upnp:artist><dc:creator>").append(Xml.escape(it)).append("</dc:creator>") }
            item.album?.let { append("<upnp:album>").append(Xml.escape(it)).append("</upnp:album>") }
            item.artUrl?.let { append("<upnp:albumArtURI>").append(Xml.escape(it)).append("</upnp:albumArtURI>") }
            append("<upnp:class>object.item.audioItem.musicTrack</upnp:class>")
            append("<res protocolInfo=\"http-get:*:${Xml.escape(item.mime)}:${MediaServer.contentFeatures(null)}\"")
            if (item.seconds > 0) append(" duration=\"${clock(item.seconds)}.000\"")
            append(">").append(Xml.escape(item.url)).append("</res>")
            append("</item></DIDL-Lite>")
        }

        fun clock(s: Double): String {
            val t = s.toLong().coerceAtLeast(0)
            return "%d:%02d:%02d".format(t / 3600, t / 60 % 60, t % 60)
        }

        fun seconds(text: String?): Double {
            val t = text?.trim() ?: return 0.0
            if (t.isEmpty() || t.startsWith("NOT_")) return 0.0
            val parts = t.split(':')
            if (parts.size != 3) return 0.0
            return (parts[0].toDoubleOrNull() ?: 0.0) * 3600 + (parts[1].toDoubleOrNull() ?: 0.0) * 60 + (parts[2].toDoubleOrNull() ?: 0.0)
        }
    }
}
