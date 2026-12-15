package app.nimbeat.library

import androidx.test.core.app.ApplicationProvider
import app.nimbeat.library.db.PlaylistOrigin
import app.nimbeat.library.db.SourceEntity
import app.nimbeat.library.db.SourceKind
import app.nimbeat.library.playlists.Candidate
import app.nimbeat.library.playlists.ImportedPlaylist
import app.nimbeat.library.playlists.Match
import app.nimbeat.library.playlists.PlaylistFiles
import app.nimbeat.library.playlists.PlaylistLinks
import app.nimbeat.library.playlists.PlaylistMatcher
import app.nimbeat.library.playlists.Playlists
import app.nimbeat.library.scan.LibrarySource
import app.nimbeat.library.scan.Listing
import app.nimbeat.library.scan.Scanner
import app.nimbeat.library.scan.SourceFile
import app.nimbeat.library.tags.RangeReader
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** Playlists (fase 6, D-131): M3U/PLS, enlaces de servicios, emparejamiento D-52, edición y actualizar. */
@RunWith(RobolectricTestRunner::class)
class PlaylistsTest {
    private class Fake(val files: Map<String, ByteArray>) : LibrarySource {
        override val concurrency = 1
        override suspend fun list(onFound: (Int) -> Unit) =
            Listing(files.map { (p, d) -> SourceFile("id:$p", "content://x/$p", p, d.size.toLong(), "1") }, emptyList())
        override suspend fun <T> open(file: SourceFile, block: suspend (RangeReader) -> T): T {
            val d = files.getValue(file.path)
            return block(RangeReader(d.size.toLong()) { o, l -> d.copyOfRange(o.toInt(), (o + l).toInt()) })
        }
        override suspend fun image(file: SourceFile, max: Int): ByteArray? = null
    }

    private lateinit var library: Library

    @Before fun setUp() = runBlocking(Dispatchers.IO) {
        library = Library(ApplicationProvider.getApplicationContext(), "clave", MemoryCredentials())
        val id = library.dao.insertSource(SourceEntity(kind = SourceKind.LOCAL, name = "Música", root = "content://x"))
        Scanner(library.db, ArtStore(ApplicationProvider.getApplicationContext())).scan(id, Fake(mapOf(
            "Soda Stereo/Canción Animal/01 - Un Millón de Años Luz.flac" to flac("TITLE=Un Millón de Años Luz", "ARTIST=Soda Stereo",
                "ALBUM=Canción Animal", "ISRC=ARF019000123", seconds = 300),
            "Soda Stereo/Canción Animal/02 - De Música Ligera.flac" to flac("TITLE=De Música Ligera", "ARTIST=Soda Stereo",
                "ALBUM=Canción Animal", "MUSICBRAINZ_TRACKID=aaaaaaaa-0000-0000-0000-000000000001", seconds = 213),
            "Soda Stereo/Comfort y Música para Volar/01 - De Música Ligera.flac" to flac("TITLE=De Música Ligera", "ARTIST=Soda Stereo",
                "ALBUM=Comfort y Música para Volar", seconds = 260),
            "Cerati/Bocanada/03 - Puente.flac" to flac("TITLE=Puente", "ARTIST=Gustavo Cerati", "ALBUM=Bocanada", seconds = 300),
            "Cerati/Siempre es Hoy/01 - Puente.flac" to flac("TITLE=Otra", "ARTIST=Gustavo Cerati", "ALBUM=Siempre es Hoy", seconds = 100),
        ))) {}
    }

    @After fun tearDown() = library.db.close()

    private fun matcher() = PlaylistMatcher(library.dao)
    private fun titleOf(f: PlaylistMatcher.Found?) = f?.let { it.track.title + " / " + it.track.album }

    @Test fun matchingOrder() = runBlocking(Dispatchers.IO) {
        val m = matcher()
        // MBID e ISRC, aunque el texto no coincida
        assertEquals(Match.MBID, m.match(Candidate("x", "y", mbRecording = "AAAAAAAA-0000-0000-0000-000000000001"))?.by)
        assertEquals("Un Millón de Años Luz / Canción Animal", titleOf(m.match(Candidate("x", "y", isrc = "AR-F01-90-00123"))))
        // Ruta de un M3U de Windows: el nombre se repite en dos álbumes; decide la carpeta
        val p = m.match(Candidate("", "", path = "D:\\Musica\\Soda Stereo\\Comfort y Música para Volar\\01 - De Música Ligera.flac"))
        assertEquals(Match.PATH, p?.by); assertEquals("De Música Ligera / Comfort y Música para Volar", titleOf(p))
        // Mismo nombre de archivo sin carpeta que ayude: no adivina por la ruta, decide por título (Puente)
        assertEquals("Puente / Bocanada", titleOf(m.match(Candidate("Puente", "Gustavo Cerati", path = "x/01 - Puente.flac"))))
        // Datos: sin tildes, "Remastered" y varios artistas; la duración elige la versión
        val d = m.match(Candidate("De Musica Ligera - Remastered 2007", "Soda Stereo, Otro", durationMs = 259_000))
        assertEquals(Match.DATA, d?.by); assertEquals("De Música Ligera / Comfort y Música para Volar", titleOf(d))
        // El álbum también elige
        assertEquals("De Música Ligera / Canción Animal", titleOf(m.match(Candidate("De música ligera", "SODA STEREO", album = "Canción Animal"))))
        // Lo que no está
        assertNull(m.match(Candidate("Persiana Americana", "Soda Stereo")))
    }

    @Test fun filesAreParsed() {
        val m3u = PlaylistFiles.parse("Viaje.m3u8", "#EXTM3U\n#PLAYLIST:De viaje\n#EXTINF:300,Soda Stereo - Un Millón de Años Luz\n" +
            "../Soda Stereo/Canción Animal/01 - Un Millón de Años Luz.flac\nhttp://radio.example/stream\nCerati\\Bocanada\\03 - Puente.flac\n").single()
        assertEquals("De viaje", m3u.name)
        assertEquals(2, m3u.items.size)
        assertEquals("Soda Stereo", m3u.items[0].artist); assertEquals(300_000, m3u.items[0].durationMs)
        assertEquals("Puente", m3u.items[1].title); assertEquals("Bocanada", m3u.items[1].album)

        val pls = PlaylistFiles.parse("x.pls", "[playlist]\nFile1=a/b/02 - Uno.mp3\nTitle1=Banda - Uno\nLength1=200\nNumberOfEntries=1\n").single()
        assertEquals(Candidate("Uno", "Banda", "b", 200_000, path = "a/b/02 - Uno.mp3"), pls.items.single())

        // Codificación de M3U viejos de Windows
        assertEquals("Canción", Playlists.decode("Canción".toByteArray(charset("windows-1252"))))
    }

    @Test fun importEditAndRematch() = runBlocking(Dispatchers.IO) {
        val pl = library.playlists
        val (id, matched) = pl.save(ImportedPlaylist("Mix", listOf(
            Candidate("Puente", "Gustavo Cerati"),
            Candidate("Persiana Americana", "Soda Stereo"),
            Candidate("Un Millón de Años Luz", "Soda Stereo"),
        ), ref = "mix.m3u"), PlaylistOrigin.M3U)
        assertEquals(2, matched)
        var items = pl.items(id).first()
        assertEquals(listOf("Puente", "Persiana Americana", "Un Millón de Años Luz"), items.map { it.title })
        assertNull(items[1].trackId)
        assertEquals(1, pl.all().first().single().unmatched)

        // Vincular a mano, reordenar, quitar
        val luz = items[2].trackId!!
        pl.link(items[1].id, luz).join()
        pl.move(id, 2, 0).join()
        items = pl.items(id).first()
        assertEquals(listOf("Un Millón de Años Luz", "Puente", "Persiana Americana"), items.map { it.title })
        assertEquals(Match.MANUAL, items[2].matchedBy); assertEquals(luz, items[2].trackId)
        pl.remove(items[1].id).join()
        assertEquals(2, pl.items(id).first().size)

        // Volver a importar la misma playlist: se reemplaza y el vínculo a mano se conserva
        val (again, _) = pl.save(ImportedPlaylist("Mix 2", listOf(Candidate("Persiana Americana", "Soda Stereo"), Candidate("Nueva", "X")),
            ref = "mix.m3u"), PlaylistOrigin.M3U)
        assertEquals(id, again)
        items = pl.items(id).first()
        assertEquals("Mix 2", pl.all().first().single().name)
        assertEquals(luz, items[0].trackId)

        // Agregar desde la biblioteca y crear con canciones
        val puente = library.dao.tracksByKey("gustavo cerati|puente").first().id
        val nueva = pl.create("Mías", listOf(puente))
        assertEquals(listOf(puente), pl.items(nueva).first().map { it.trackId })

        // "Nueva" aparece en la biblioteca: el reintento la empareja
        val unmatched = pl.items(id).first().single { it.title == "Nueva" }
        assertNull(unmatched.trackId)
        library.dao.updateTrack(library.dao.track(puente)!!.copy(matchKey = "x|nueva"))
        pl.rematch().join()
        assertTrue(pl.items(id).first().single { it.title == "Nueva" }.trackId != null)
    }

    @Test fun phoneCopyOrQuality() = runBlocking(Dispatchers.IO) {
        assertEquals(false, library.preferQuality)
        library.preferQuality = true
        assertEquals(true, library.preferQuality)
    }

    @Test fun linksAreRecognized() {
        fun d(u: String) = PlaylistLinks.detect(u)?.let { it.origin + ":" + it.id }
        assertEquals("SPOTIFY:37i9dQZF1DWXRqgorJj26U", d("https://open.spotify.com/playlist/37i9dQZF1DWXRqgorJj26U?si=abc"))
        assertEquals("SPOTIFY:37i9dQZF1DWXRqgorJj26U", d("Escucha esto en Spotify: https://open.spotify.com/intl-es/playlist/37i9dQZF1DWXRqgorJj26U"))
        assertEquals("SPOTIFY:37i9dQZF1DWXRqgorJj26U", d("open.spotify.com/embed/playlist/37i9dQZF1DWXRqgorJj26U"))
        assertNull(d("https://open.spotify.com/album/37i9dQZF1DWXRqgorJj26U"))
        assertEquals("APPLE:pl.8bcfc932e5d14db0baabaa95726b1aed", d("https://music.apple.com/cl/playlist/classic-rock-bbq/pl.8bcfc932e5d14db0baabaa95726b1aed"))
        assertEquals("cl", PlaylistLinks.detect("https://music.apple.com/cl/playlist/x/pl.abc123")?.country)
        assertEquals("TIDAL:36ea71a8-445e-41a4-82ab-6628c581535d", d("https://tidal.com/browse/playlist/36ea71a8-445e-41a4-82ab-6628c581535d"))
        assertEquals("TIDAL:36ea71a8-445e-41a4-82ab-6628c581535d", d("https://listen.tidal.com/playlist/36EA71A8-445E-41A4-82AB-6628C581535D"))
        assertNull(d("https://www.youtube.com/playlist?list=PL123"))
        assertTrue(PlaylistLinks.isShortLink("https://spotify.link/AbCdEf"))
    }

    @Test fun servicePagesAreRead() {
        val spotify = PlaylistLinks.parseSpotify("""<html><script id="__NEXT_DATA__" type="application/json">{"props":{"pageProps":{"state":{"data":
            {"entity":{"name":"Rock Classics","trackList":[{"title":"Dreams - 2004 Remaster","subtitle":"Fleetwood Mac","duration":257800,"entityType":"track"},
            {"title":"Ep","subtitle":"x","duration":1,"entityType":"episode"}]}}}}}}</script></html>""")
        assertEquals("Rock Classics", spotify.name)
        assertEquals(listOf(Candidate("Dreams - 2004 Remaster", "Fleetwood Mac", durationMs = 257_800)), spotify.items)

        val apple = PlaylistLinks.parseApple("""<title>&#x200e;Classic Rock BBQ - Playlist - Apple Music</title>
            <script type="application/json" id="serialized-server-data">{"data":[{"sections":[{"items":[
            {"id":"a1","title":"My Generation","artistName":"The Who","duration":198707,"tertiaryLinks":[{"title":"My Generation (Deluxe)"}]},
            {"id":"a1","title":"My Generation","artistName":"The Who","duration":198707},
            {"id":"a2","title":"Gimme Shelter","artistName":"The Rolling Stones","duration":"270000"}]}]}]}</script>"trackCount":3""")
        assertEquals("Classic Rock BBQ", apple.name)
        assertEquals(3, apple.total)
        assertEquals(listOf(Candidate("My Generation", "The Who", "My Generation (Deluxe)", 198_707),
            Candidate("Gimme Shelter", "The Rolling Stones", "", 270_000)), apple.items)

        val tidal = PlaylistLinks.parseTidal("""<h1 class="media-album" title="Album: Pop Hits"><a href="x">Pop Hits</a></h1>
            <list-item tabindex="1" role="listitem" product-id="570268437" product-type="track" >
            <span slot="title">Housewife</span><span slot="artist"><a href="x">Tate McRae</a></span><time slot="duration">3:29</time></list-item>
            <list-item product-id="9" product-type="video"><span slot="title">Vid</span></list-item>
            <script>window.tidalMediaSessionMetadata={"570268437":{"album":"So Close","artist":"Tate McRae","title":"Housewife"}};</script>""")
        assertEquals("Pop Hits", tidal.name)
        assertEquals(listOf(Candidate("Housewife", "Tate McRae", "So Close", 209_000)), tidal.items)

        assertTrue(runCatching { PlaylistLinks.parseSpotify("<html></html>") }.isFailure)
    }

    @Test fun spotifyWebPlayerIsRead() {
        assertEquals("tok123", PlaylistLinks.spotifyToken("""<script id="__NEXT_DATA__" type="application/json">{"props":{"pageProps":{"state":
            {"settings":{"session":{"accessToken":"tok123","isAnonymous":true}}}}}}</script>"""))
        val chunk = PlaylistLinks.parseSpotifyQuery("""{"data":{"playlistV2":{"__typename":"Playlist","name":"All Out 80s","content":{"totalCount":150,"items":[
            {"itemV2":{"__typename":"TrackResponseWrapper","data":{"name":"Danger Zone","trackDuration":{"totalMilliseconds":215133},
              "artists":{"items":[{"profile":{"name":"Kenny Loggins"}}]},"albumOfTrack":{"name":"Top Gun"}}}},
            {"itemV2":{"__typename":"LocalTrackResponseWrapper","data":{"name":"x"}}}]}}}}""")!!
        assertEquals("All Out 80s", chunk.name)
        assertEquals(150, chunk.total)
        assertEquals(2, chunk.read)
        assertEquals(listOf(Candidate("Danger Zone", "Kenny Loggins", "Top Gun", 215_133)), chunk.items)
        assertEquals(null, PlaylistLinks.parseSpotifyQuery("""{"errors":[{"message":"PersistedQueryNotFound"}]}"""))
        val hash = "9d10e82a075b6d371a5a8161fc8b1b802ca55971d52bb79d127a0251a432c57e"
        assertEquals(hash, PlaylistLinks.spotifyQueryHash("""let mx=new a1.l("fetchPlaylist","query","$hash",null)"""))
    }

    @Test fun updateFromLinkAsksAboutRemoved() = runBlocking(Dispatchers.IO) {
        val pl = library.playlists
        val (id, _) = pl.save(ImportedPlaylist("Mix", listOf(
            Candidate("Puente", "Gustavo Cerati"), Candidate("Vieja", "X"), Candidate("Otra vieja", "Y"),
        ), ref = "https://tidal.com/playlist/1"), PlaylistOrigin.TIDAL)
        val puente = library.dao.tracksByKey("gustavo cerati|puente").first().id
        pl.add(id, listOf(puente)).join()     // agregada a mano: nunca cuenta como quitada
        val entity = library.dao.playlist(id)!!
        val page = PlaylistLinks.Page("Mix", listOf(Candidate("Puente", "Gustavo Cerati"), Candidate("Persiana Americana", "Soda Stereo")))
        val u = Playlists.diff(entity, library.dao.playlistItemEntities(id), page, PlaylistOrigin.TIDAL)
        assertEquals(listOf("Persiana Americana"), u.added.map { it.title })
        assertEquals(listOf("Vieja", "Otra vieja"), u.removed.map { it.title })
        // El usuario elige quitar solo "Vieja"
        pl.applyUpdate(u, setOf(u.removed.first().id))
        val titles = pl.items(id).first().map { it.title }
        assertEquals(listOf("Puente", "Otra vieja", "Puente", "Persiana Americana"), titles)
        assertTrue(pl.items(id).first()[2].userAdded)
        // Spotify mostró 100: no se puede saber qué se quitó
        val partial = Playlists.diff(entity, library.dao.playlistItemEntities(id),
            PlaylistLinks.Page("Mix", List(100) { Candidate("T$it", "A") }), PlaylistOrigin.SPOTIFY)
        assertTrue(partial.partial); assertTrue(partial.removed.isEmpty())
    }

    @Test fun undoAndCopies() = runBlocking(Dispatchers.IO) {
        val pl = library.playlists
        val puente = library.dao.tracksByKey("gustavo cerati|puente").first().id
        val id = pl.create("Mías", listOf(puente), description = "para el auto")
        assertEquals("para el auto", pl.all().first().single { it.id == id }.description)
        val item = pl.items(id).first().single()
        val removed = pl.removeForUndo(item.id)!!
        assertTrue(pl.items(id).first().isEmpty())
        pl.restore(removed).join()
        assertEquals(listOf(puente), pl.items(id).first().map { it.trackId })
        pl.reorder(id, listOf(item.id)).join()

        val look = library.looksOf(listOf(puente)).getValue(puente)
        assertEquals(1, look.copies.size)
        assertTrue(look.copies.single().plays)
        assertEquals(false, look.copies.single().cloud)
    }
}
