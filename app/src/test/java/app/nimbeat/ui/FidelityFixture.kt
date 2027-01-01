package app.nimbeat.ui

import android.content.Context
import app.nimbeat.library.Library
import app.nimbeat.library.MemoryCredentials
import app.nimbeat.library.Names
import app.nimbeat.library.db.AlbumEntity
import app.nimbeat.library.db.ArtistEntity
import app.nimbeat.library.db.InstanceEntity
import app.nimbeat.library.db.PlayEntity
import app.nimbeat.library.db.PlaylistEntity
import app.nimbeat.library.db.PlaylistItemEntity
import app.nimbeat.library.db.PlaylistOrigin
import app.nimbeat.library.db.SourceEntity
import app.nimbeat.library.db.SourceKind
import app.nimbeat.library.db.TrackArtistEntity
import app.nimbeat.library.db.TrackEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import java.io.File
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import kotlin.math.roundToInt

/**
 * Los datos de muestra del prototipo aprobado, tal como los consume FidelityShotsTest (D-170, F0).
 *
 * Los álbumes, pistas, fuentes y playlists salen de docs/rediseno/fidelidad/prototipo/home/data.js, copiado sin
 * cambios a src/test/resources/fidelity/data.json. Las cantidades del prototipo son las de la biblioteca completa
 * (4.318 canciones únicas y 612 que están en más de una fuente), así que las filas que faltan se completan con un
 * único álbum sintético al final de la biblioteca. Así las cifras, el orden y lo visible coinciden, sin meter datos
 * de prueba en el APK. Las portadas se generan con herramientas/render-covers.py.
 */
internal object FidelityFixture {
    const val TOTAL_TRACKS = 4318
    const val DUPLICATED_TRACKS = 612

    data class Seeded(
        val library: Library,
        val sources: Map<String, Long>,
        val albums: Map<String, Long>,
        val tracks: Map<String, List<Long>>,
        val covers: Map<String, String>,
    ) {
        /** Cuántas canciones se ven en Mi música: todas menos las que solo están en Tidal (D-349). */
        val own: Int by lazy { runBlocking(Dispatchers.IO) { library.dao.trackCountIn(app.nimbeat.library.db.OWN_SOURCES).first() } }
    }

    private data class SourceSpec(val key: String, val kind: String, val name: String, val root: String, val account: String, val songs: Int)
    private data class Quality(val format: String, val bits: Int, val rate: Int, val kbps: Int)
    private data class RealTrack(
        val id: Long, val albumKey: String, val albumDbKey: String, val title: String, val artist: String,
        val album: String, val durationMs: Long, val matchKey: String,
    )

    private val sources = listOf(
        SourceSpec("dropbox", SourceKind.DROPBOX, "Dropbox", "/Music", "Personal account", 1712),
        SourceSpec("nas", SourceKind.SMB, "NAS", "smb://nas.local/music", "", 1292),
        SourceSpec("phone", SourceKind.LOCAL, "Phone", "content://nimbeat.fidelity/primary:Music", "", 1204),
        SourceSpec("tidal", SourceKind.TIDAL, "Tidal", "tidal://nimbeat.fidelity", "", 410),
        SourceSpec("jellyfin", SourceKind.JELLYFIN, "Jellyfin", "https://jellyfin.home:8096", "", 312),
    )

    /** Un álbum en el orden del prototipo; también fija cuál es su copia principal. */
    private val albumOrder = listOf("ram", "artaud", "rumours", "train", "kob", "bocanada", "clics", "amor", "animal")

    private fun quality(q: String, format: String): Quality {
        if (q == "DSD64") return Quality(format, 1, 2_822_400, 5_645)
        val (bits, rate) = q.split("/")
        val hz = (rate.replace(',', '.').toDouble() * 1000).roundToInt()
        return Quality(format, bits.toInt(), hz, (hz.toLong() * bits.toInt() * 2 / 1000).toInt())
    }

    private fun json(): JSONObject {
        val text = FidelityFixture::class.java.getResourceAsStream("/fidelity/data.json")
            ?.use { it.readBytes().toString(Charsets.UTF_8) }
            ?: error("Falta el recurso de pruebas fidelity/data.json")
        return JSONObject(text)
    }

    private fun covers(context: Context): Map<String, String> {
        val dir = File(context.filesDir, "fidelity-covers").apply { mkdirs() }
        return listOf("animal", "amor", "bocanada", "kob", "train", "clics", "artaud", "rumours", "ram", "c1", "c2", "c3")
            .associateWith { id ->
                val dest = File(dir, "$id.png")
                if (!dest.exists()) {
                    val input = FidelityFixture::class.java.getResourceAsStream("/fidelity/covers/$id.png")
                        ?: error("Falta la portada de prueba $id")
                    input.use { source -> dest.outputStream().use(source::copyTo) }
                }
                dest.absolutePath
            }
    }

    /** Crea una biblioteca nueva con los datos del prototipo. No usa la red ni el motor de audio. */
    fun seed(context: Context, tidalHosts: Pair<String, String>? = null): Seeded {
        val nb = json()
        val library = Library(context, "clave", MemoryCredentials(),
            tidalKeys = app.nimbeat.library.tidal.TidalKeys("fidelity-device", "fidelity-secret", "fidelity-pkce", "fidelity-pkce-secret"),
            tidalHosts = tidalHosts).also { it.onlineCheck = { true } }
        val dao = library.dao
        val art = covers(context)
        val sourceIds = LinkedHashMap<String, Long>()
        val albumIds = LinkedHashMap<String, Long>()
        val albumKeys = HashMap<String, String>()
        val trackIds = LinkedHashMap<String, List<Long>>()
        val realTracks = ArrayList<RealTrack>()
        val realBySource = IntArray(sources.size)
        val now = System.currentTimeMillis()
        val zone = ZoneId.systemDefault()

        runBlocking(Dispatchers.IO) {
            library.db.runInTransaction {
                val sourceJson = nb.getJSONArray("SRC")
                for ((index, spec) in sources.withIndex()) {
                    val j = sourceJson.getJSONObject(index)
                    check(j.getString("id") == spec.key)
                    val id = dao.insertSource(SourceEntity(
                        kind = spec.kind, name = spec.name, root = spec.root, account = spec.account,
                        lastScanAt = now - (index + 1) * 60_000L,
                    ))
                    sourceIds[spec.key] = id
                }

                fun artistId(name: String): Long {
                    val key = Names.key(name)
                    val inserted = dao.insertArtist(ArtistEntity(key = key, name = name))
                    return if (inserted > 0) inserted else dao.artistId(key) ?: error("No se pudo crear el artista $name")
                }

                val albumsJson = nb.getJSONArray("ALB")
                for (i in 0 until albumsJson.length()) {
                    val a = albumsJson.getJSONObject(i)
                    val albumKey = a.getString("id")
                    val title = a.getString("t")
                    val artist = a.getString("a")
                    val year = a.getInt("y")
                    val declaredQuality = a.getString("q")
                    val declaredFormat = a.getString("fmt")
                    val qx = a.optJSONObject("qx")
                    val src = a.getJSONArray("src").let { array -> List(array.length()) { array.getString(it) } }
                    val trackTitles = a.getJSONArray("tr").let { array -> List(array.length()) { array.getString(it) } }
                    val durations = a.getJSONArray("d").let { array -> List(array.length()) { array.getInt(it) } }
                    val dbKey = "fidelity:$albumKey"
                    val albumId = dao.insertAlbum(AlbumEntity(
                        key = dbKey, title = title, artist = artist, year = year, artPath = art.getValue(albumKey),
                    ))
                    check(albumId > 0) { "No se pudo crear el álbum $albumKey" }
                    albumIds[albumKey] = albumId
                    albumKeys[albumKey] = dbKey
                    val artistId = artistId(artist)
                    val ids = ArrayList<Long>(trackTitles.size)
                    // Los tres primeros llegaron en las últimas horas; el resto tiene más de un día. Así «new albums»
                    // puede contar 3 de verdad y el orden de "Recently added" sigue siendo ram, artaud, rumours, train…
                    val order = albumOrder.indexOf(albumKey).coerceAtLeast(0)
                    val addedAt = when (order) { 0 -> now; 1 -> now - 3_600_000L; 2 -> now - 7_200_000L; else -> now - (order + 1) * 86_400_000L }
                    for (trackIndex in trackTitles.indices) {
                        val trackTitle = trackTitles[trackIndex]
                        val trackQualityText = qx?.optString((trackIndex + 1).toString())?.takeIf { it.isNotEmpty() } ?: declaredQuality
                        val primaryQuality = quality(trackQualityText, declaredFormat)
                        val matchKey = Names.key(artist) + "|" + Names.key(trackTitle)
                        val trackId = dao.insertTrack(TrackEntity(
                            title = trackTitle, artist = artist, albumId = albumId, album = title, albumArtist = artist,
                            disc = 1, number = trackIndex + 1, year = year, genre = "", durationMs = durations[trackIndex] * 1000L,
                            matchKey = matchKey, isrc = "", mbRecording = "",
                        ))
                        check(trackId > 0)
                        dao.insertTrackArtist(TrackArtistEntity(trackId, TrackArtistEntity.TRACK, artistId, 0))
                        dao.insertTrackArtist(TrackArtistEntity(trackId, TrackArtistEntity.ALBUM, artistId, 0))
                        ids += trackId
                        realTracks += RealTrack(trackId, albumKey, dbKey, trackTitle, artist, title, durations[trackIndex] * 1000L, matchKey)
                        for ((copyIndex, sourceKey) in src.withIndex()) {
                            val copyQuality = if (copyIndex == 0) primaryQuality else
                                if (declaredQuality == "16/44.1") Quality("MP3", 16, 44_100, 320) else Quality("FLAC", 16, 44_100, 1_411)
                            val sourceSpecIndex = sources.indexOfFirst { it.key == sourceKey }
                            require(sourceSpecIndex >= 0) { "Fuente desconocida $sourceKey" }
                            realBySource[sourceSpecIndex]++
                            val number = (trackIndex + 1).toString().padStart(2, '0')
                            val path = "$artist/$title/$number.${copyQuality.format.lowercase()}"
                            val duration = durations[trackIndex]
                            dao.insertInstance(InstanceEntity(
                                sourceId = sourceIds.getValue(sourceKey), location = "fidelity:${albumKey}:${trackIndex + 1}",
                                uri = "file:///fidelity/$sourceKey/${albumKey}/${trackIndex + 1}.${copyQuality.format.lowercase()}",
                                path = path, folder = "$artist/$title", rev = "fidelity-1",
                                size = copyQuality.kbps * 1000L * duration / 8, trackId = trackId,
                                format = copyQuality.format, title = trackTitle, artist = artist, album = title, albumArtist = artist,
                                genre = "", year = year, disc = 1, number = trackIndex + 1, durationMs = durations[trackIndex] * 1000L,
                                sampleRate = copyQuality.rate, bitDepth = copyQuality.bits, channels = 2, bitrateKbps = copyQuality.kbps,
                                isrc = "", mbRecording = "", fromPath = false, scannedAt = addedAt,
                            ))
                        }
                    }
                    trackIds[albumKey] = ids
                }

                require(realTracks.size == 87)
                val realInstances = realBySource.sum()
                val realDuplicateCopies = realTracks.sumOf { track -> albumSrc(track.albumKey).size - 1 }
                val fillerCount = TOTAL_TRACKS - realTracks.size
                val fillerDuplicated = DUPLICATED_TRACKS - realDuplicateCopies
                val targetInstances = sources.sumOf { it.songs }
                val fillerInstances = targetInstances - realInstances
                require(fillerDuplicated in 0..fillerCount)
                require(realDuplicateCopies == 43 && realInstances == 130)
                require(fillerCount + fillerDuplicated == fillerInstances)

                val fillerArtistId = artistId("zzz Archive")
                val fillerAlbumId = dao.insertAlbum(AlbumEntity(
                    key = "fidelity:filler", title = "Archive", artist = "zzz Archive", year = 2000, artPath = null,
                ))
                require(fillerAlbumId > 0)
                val duplicatePairs = listOf(0 to 1, 0 to 2, 0 to 3, 0 to 4, 1 to 2, 1 to 3, 1 to 4, 2 to 3, 2 to 4, 3 to 4)
                val duplicateUse = IntArray(sources.size)

                fun fillerTrack(index: Int, sourceIndexes: List<Int>) {
                    val title = "zzz Archive ${(index + 1).toString().padStart(4, '0')}"
                    val trackId = dao.insertTrack(TrackEntity(
                        title = title, artist = "zzz Archive", albumId = fillerAlbumId, album = "Archive",
                        albumArtist = "zzz Archive", disc = 1, number = index + 1, year = 2000, genre = "",
                        durationMs = 180_000L, matchKey = "zzz archive|" + Names.key(title), isrc = "", mbRecording = "",
                    ))
                    dao.insertTrackArtist(TrackArtistEntity(trackId, TrackArtistEntity.TRACK, fillerArtistId, 0))
                    dao.insertTrackArtist(TrackArtistEntity(trackId, TrackArtistEntity.ALBUM, fillerArtistId, 0))
                    for (sourceIndex in sourceIndexes) {
                        val spec = sources[sourceIndex]
                        dao.insertInstance(InstanceEntity(
                            sourceId = sourceIds.getValue(spec.key), location = "fidelity:filler:${index + 1}",
                            uri = "file:///fidelity/${spec.key}/filler/${index + 1}.flac",
                            path = "zzz Archive/Archive/${(index + 1).toString().padStart(4, '0')}.flac",
                            folder = "zzz Archive/Archive", rev = "fidelity-1", size = 30_000_000L, trackId = trackId,
                            format = "FLAC", title = title, artist = "zzz Archive", album = "Archive", albumArtist = "zzz Archive",
                            genre = "", year = 2000, disc = 1, number = index + 1, durationMs = 180_000L,
                            sampleRate = 44_100, bitDepth = 16, channels = 2, bitrateKbps = 1_411,
                            isrc = "", mbRecording = "", fromPath = false, scannedAt = now - 365L * 24 * 3_600_000L,
                        ))
                    }
                }

                for (index in 0 until fillerDuplicated) {
                    val (a, b) = duplicatePairs[index % duplicatePairs.size]
                    duplicateUse[a]++
                    duplicateUse[b]++
                    fillerTrack(index, listOf(a, b))
                }
                val remaining = IntArray(sources.size) { i ->
                    sources[i].songs - realBySource[i] - duplicateUse[i]
                }
                require(remaining.all { it >= 0 })
                require(remaining.sum() == fillerCount - fillerDuplicated)
                var fillerIndex = fillerDuplicated
                for (sourceIndex in sources.indices) repeat(remaining[sourceIndex]) {
                    fillerTrack(fillerIndex++, listOf(sourceIndex))
                }
                require(fillerIndex == fillerCount)

                seedPlaylists(dao, realTracks, albumKeys, sourceIds, now)
                seedHistory(dao, trackIds, albumIds, sourceIds, zone, now)
            }
        }

        val seeded = Seeded(library, sourceIds, albumIds, trackIds, art)
        verify(seeded)
        return seeded
    }

    private fun albumSrc(albumKey: String): List<String> {
        val albums = json().getJSONArray("ALB")
        for (i in 0 until albums.length()) {
            val a = albums.getJSONObject(i)
            if (a.getString("id") == albumKey) {
                val src = a.getJSONArray("src")
                return List(src.length()) { src.getString(it) }
            }
        }
        error("No está el álbum $albumKey")
    }

    private fun seedPlaylists(
        dao: app.nimbeat.library.db.LibraryDao, tracks: List<RealTrack>, albumKeys: Map<String, String>,
        sourceIds: Map<String, Long>, now: Long,
    ) {
        fun item(t: RealTrack, playlistId: Long, position: Int) = PlaylistItemEntity(
            playlistId = playlistId, position = position, title = t.title, artist = t.artist, album = t.album,
            durationMs = t.durationMs, matchKey = t.matchKey, albumKey = albumKeys.getValue(t.albumKey),
            matchedBy = "DATOS", addedAt = now,
        )
        fun of(vararg keys: String): List<RealTrack> = tracks.filter { it.albumKey in keys }

        // Me gusta no es una PlaylistEntity de Nimbeat: se guarda por canción (como en la app real).
        val liked = LinkedHashSet<RealTrack>()
        tracks.firstOrNull { it.albumKey == "animal" && it.title == "Un millón de años luz" }?.let(liked::add)
        tracks.firstOrNull { it.albumKey == "kob" && it.title == "So What" }?.let(liked::add)
        tracks.firstOrNull { it.albumKey == "bocanada" && it.title == "Tabú" }?.let(liked::add)
        tracks.firstOrNull { it.albumKey == "amor" && it.title == "El amor después del amor" }?.let(liked::add)
        liked.addAll(tracks)
        liked.toList().take(84).forEachIndexed { index, t -> dao.like(t.id, now - index * 60_000L) }

        fun playlist(name: String, origin: String, description: String, updatedAt: Long, items: List<RealTrack>,
                     extra: List<RealTrack> = emptyList(), remoteTotal: Int? = null): Long {
            val id = dao.insertPlaylist(PlaylistEntity(
                name = name, origin = origin, originRef = "fidelity:$name", createdAt = now - 10_000L,
                updatedAt = updatedAt, description = description, refreshedAt = if (remoteTotal != null) now else 0,
                remoteTotal = remoteTotal,
            ))
            val entities = (items + extra).mapIndexed { position, t -> item(t, id, position) }
            dao.insertPlaylistItems(entities)
            return id
        }

        val rock = (of("clics") + of("artaud") + of("animal") + of("amor") + tracks).distinctBy { it.id }.take(42)
        playlist("Rock nacional", PlaylistOrigin.NIMBEAT, "Sundays, loud", now, rock)

        val jazzPool = of("kob") + of("train")
        val jazz = List(28) { jazzPool[it % jazzPool.size] }
        playlist("Late night jazz", PlaylistOrigin.TIDAL_SYNC, "", now - 1_000L, jazz)

        val domGroups = listOf(of("rumours"), of("ram"), of("amor"), of("bocanada"))
        val domMatched = List(36) { i ->
            val group = domGroups[i % domGroups.size]
            group[(i / domGroups.size) % group.size]
        }
        val domId = dao.insertPlaylist(PlaylistEntity(
            name = "Domingo", origin = PlaylistOrigin.SPOTIFY, originRef = "fidelity:Domingo", createdAt = now - 10_000L,
            updatedAt = now - 2_000L, description = "", refreshedAt = now, remoteTotal = 40,
        ))
        val domItems = domMatched.mapIndexed { pos, t -> item(t, domId, pos) } +
            List(4) { pos ->
                PlaylistItemEntity(
                    playlistId = domId, position = 36 + pos, title = "Missing song ${pos + 1}", artist = "Not in your library",
                    album = "Domingo", durationMs = 0, matchKey = null, albumKey = "", matchedBy = "", addedAt = now,
                )
            }
        dao.insertPlaylistItems(domItems)
    }

    private fun seedHistory(
        dao: app.nimbeat.library.db.LibraryDao, trackIds: Map<String, List<Long>>, albumIds: Map<String, Long>,
        sourceIds: Map<String, Long>, zone: ZoneId, now: Long,
    ) {
        val today = LocalDate.now(zone)
        // Días relativos a hoy para que la agrupación local (Today / Yesterday / This week) sea estable.
        val histogram = listOf(
            History("animal", 1, 0, "21:31"), History("animal", 0, 0, "21:27"),
            History("kob", 1, 0, "19:02"), History("kob", 0, 0, "18:53"),
            History("bocanada", 2, 1, "23:10"), History("bocanada", 0, 1, "22:58"),
            History("clics", 3, 1, "14:20"), History("amor", 3, 2, "12:00"),
            History("rumours", 1, 3, "11:00"), History("ram", 4, 4, "10:00"),
        )
        for (entry in histogram) {
            val date = today.minusDays(entry.daysAgo)
            val playedAt = LocalDateTime.of(date, LocalTime.parse(entry.time)).atZone(zone).toInstant().toEpochMilli()
            val primarySource = albumSrc(entry.albumKey).first()
            dao.insertPlay(PlayEntity(
                sourceId = sourceIds.getValue(primarySource), location = "fidelity:${entry.albumKey}:${entry.trackIndex + 1}", playedAt = playedAt,
            ))
        }
    }

    private data class History(val albumKey: String, val trackIndex: Int, val daysAgo: Long, val time: String)

    private fun verify(seeded: Seeded) {
        val dao = seeded.library.dao
        runBlocking {
            val counts = withContextIo { dao.sourceRows().first().associate { it.name to it.files } }
            require(counts == sources.associate { it.name to it.songs }) { "Cantidades por fuente distintas: $counts" }
            require(withContextIo { dao.trackCount().first() } == TOTAL_TRACKS)
            require(withContextIo { dao.artistsIn(false, 0).first().sumOf { it.tracks } } == TOTAL_TRACKS)
            val playlists = withContextIo { dao.playlists().first() }.associateBy { it.name }
            require(playlists.getValue("Rock nacional").let { it.items == 42 && it.unmatched == 0 })
            require(playlists.getValue("Late night jazz").let { it.items == 28 && it.unmatched == 0 })
            require(playlists.getValue("Domingo").let { it.items == 40 && it.unmatched == 4 })
            require(withContextIo { dao.likeCount().first() } == 84)
        }
    }

    private suspend fun <T> withContextIo(block: suspend () -> T): T = kotlinx.coroutines.withContext(Dispatchers.IO) { block() }
}
