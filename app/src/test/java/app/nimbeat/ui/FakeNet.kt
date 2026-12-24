package app.nimbeat.ui

import app.nimbeat.library.Library
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody

/**
 * La red de una [Library] en las pruebas: nada sale del PC. Responde lo que diga [on]; lo demás es 404. Con [hold], lo que
 * contenga esos textos queda esperando hasta que se quite (así se ve «Connecting…» o la carga).
 */
internal class FakeNet(library: Library) {
    class Answer(val code: Int, val body: String)

    private val routes = java.util.concurrent.CopyOnWriteArrayList<Pair<String, (Request) -> Answer>>()
    /** Todo lo que se pidió, en orden: método y dirección. */
    val asked = java.util.concurrent.CopyOnWriteArrayList<String>()
    @Volatile var hold = emptySet<String>()

    init {
        app.nimbeat.library.LibText.english = { UiText.locale.language != "es" }   // como NimbeatApp: los motivos, en el idioma de la pantalla
        val client = library.javaClass.getDeclaredField("http").apply { isAccessible = true }.get(library) as OkHttpClient
        val answer = Interceptor { chain ->
            val r = chain.request()
            val url = r.url.toString()
            asked += r.method + " " + url
            val until = System.currentTimeMillis() + 60_000
            while (hold.any { it in url } && System.currentTimeMillis() < until) Thread.sleep(10)
            val a = routes.lastOrNull { it.first in url }?.second?.invoke(r) ?: Answer(404, "{}")
            Response.Builder().request(r).protocol(Protocol.HTTP_1_1).code(a.code).message("-").body(a.body.toResponseBody("application/json".toMediaType())).build()
        }
        OkHttpClient::class.java.getDeclaredField("interceptors").apply { isAccessible = true }.set(client, listOf(answer))
    }

    /** Lo último que se registra para una dirección es lo que vale. */
    fun on(part: String, answer: (Request) -> Answer) { routes += part to answer }
    fun on(part: String, body: String, code: Int = 200) = on(part) { Answer(code, body) }
    fun fail(part: String, e: () -> java.io.IOException) = on(part) { throw e() }
    fun count(part: String) = asked.count { part in it }

    /** Un Navidrome en [host] que acepta solo [password]. */
    fun navidrome(host: String, password: String) = on("$host/rest/ping") { r ->
        val u = r.url
        val good = md5(password + u.queryParameter("s")) == u.queryParameter("t")
        Answer(200, if (good) """{"subsonic-response":{"status":"ok","version":"1.16.1","type":"navidrome","serverVersion":"0.54"}}"""
            else """{"subsonic-response":{"status":"failed","version":"1.16.1","error":{"code":40,"message":"Wrong username or password"}}}""")
    }

    /** Una carpeta WebDAV: sus subcarpetas y cuántas canciones tiene. */
    fun webdav(url: String, folders: List<String>, songs: Int = 0) = on(url) { r ->
        val path = r.url.encodedPath.trimEnd('/')
        fun entry(name: String, dir: Boolean) = "<d:response><d:href>$path/${java.net.URLEncoder.encode(name, "UTF-8").replace("+", "%20")}${if (dir) "/" else ""}</d:href>" +
            "<d:propstat><d:prop><d:resourcetype>${if (dir) "<d:collection/>" else ""}</d:resourcetype></d:prop></d:propstat></d:response>"
        // Más adentro no hay nada: si cada subcarpeta repitiera estas, el escaneo no terminaría.
        val here = r.url.toString().trimEnd('/') == url
        Answer(207, """<?xml version="1.0"?><d:multistatus xmlns:d="DAV:">""" + (if (here) folders else emptyList()).joinToString("") { entry(it, true) } +
            (1..(if (here) songs else 0)).joinToString("") { entry("$it.flac", false) } + "</d:multistatus>")
    }

    /** Una carpeta de Dropbox; [path] vacío es la raíz. */
    fun dropbox(folders: Map<String, List<String>>, songs: Map<String, Int> = emptyMap()) = on("api.dropboxapi.com/2/files/list_folder") { r ->
        val path = org.json.JSONObject(okio.Buffer().also { r.body!!.writeTo(it) }.readUtf8()).optString("path")
        val dirs = folders[path] ?: return@on Answer(409, """{"error_summary":"other/."}""")
        Answer(200, """{"entries":[""" + (dirs.map { """{".tag":"folder","name":"$it","path_lower":"${"$path/$it".lowercase()}","path_display":"$path/$it"}""" } +
            (1..(songs[path] ?: 0)).map { """{".tag":"file","name":"$it.flac","path_lower":"$path/$it.flac","path_display":"$path/$it.flac"}""" }).joinToString(",") +
            """],"cursor":"c","has_more":false}""")
    }

    /** Plex: el código, y desde que se aprueba ([approved]), sus servidores. */
    @Volatile var approved = false
    fun plex(code: String, servers: List<Pair<String, Boolean>>) {
        on("plex.tv/api/v2/pins") { Answer(200, """{"id":1,"code":"$code","authToken":${if (approved) "\"t\"" else "null"}}""") }
        on("plex.tv/api/v2/resources", "[" + servers.joinToString(",") { (name, home) ->
            val host = name.lowercase().replace(' ', '-')
            """{"name":"$name","clientIdentifier":"$host","provides":"server","accessToken":"a","connections":[{"uri":"http://$host.home:32400","local":$home,"relay":false}]}"""
        } + "]")
    }

    /** Dropbox ya volvió del navegador: falta elegir la carpeta. */
    fun chooseDropbox(library: Library, account: app.nimbeat.library.dropbox.DropboxAccount) {
        library.dropbox.client(account.accountId).prime(app.nimbeat.library.dropbox.DropboxAuth.Token("a", null, 14_400, account.accountId))
        @Suppress("UNCHECKED_CAST")
        (library.dropbox.javaClass.getDeclaredField("_state").apply { isAccessible = true }.get(library.dropbox)
            as kotlinx.coroutines.flow.MutableStateFlow<app.nimbeat.library.dropbox.DropboxConnector.State>).value = app.nimbeat.library.dropbox.DropboxConnector.State.Choose(account)
    }

    private fun md5(s: String) = java.security.MessageDigest.getInstance("MD5").digest(s.toByteArray()).joinToString("") { "%02x".format(it) }
}
