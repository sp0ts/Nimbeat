package app.nimbeat.library

import android.net.Uri
import androidx.room.Room
import androidx.room.testing.MigrationTestHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import app.nimbeat.library.db.LibraryDatabase
import app.nimbeat.library.db.SourceEntity
import app.nimbeat.library.db.SourceKind
import app.nimbeat.library.scan.LibrarySource
import app.nimbeat.library.scan.Listing
import app.nimbeat.library.scan.Scanner
import app.nimbeat.library.scan.SourceFile
import app.nimbeat.library.stream.StreamCache
import app.nimbeat.library.tags.RangeReader
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.job
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.delay
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File

/** Descargas sin conexión (D-47), elección de la copia (D-53) y la migración que agrega su tabla sin perder la biblioteca. */
@RunWith(RobolectricTestRunner::class)
class OfflineTest {
    @get:Rule val helper = MigrationTestHelper(
        InstrumentationRegistry.getInstrumentation(), LibraryDatabase::class.java, emptyList(), FrameworkSQLiteOpenHelperFactory(),
    )

    @Test fun migrationFrom1KeepsTheLibrary() {
        helper.createDatabase("migra.db", 1).apply {
            execSQL("INSERT INTO sources (kind, name, root, account, lastScanAt) VALUES ('DROPBOX', 'Dropbox', '/M', 'dbid:1', 5)")
            close()
        }
        helper.runMigrationsAndValidate("migra.db", 2, true).apply {
            query("SELECT COUNT(*) FROM sources").use { it.moveToFirst(); assertEquals(1, it.getInt(0)) }
            query("SELECT COUNT(*) FROM offline").use { it.moveToFirst(); assertEquals(0, it.getInt(0)) }
            close()
        }
    }

    private class Fake(val files: Map<String, Pair<String, ByteArray>>) : LibrarySource {
        override val concurrency = 2
        override suspend fun list(onFound: (Int) -> Unit) =
            Listing(files.map { (p, f) -> SourceFile("id:$p", "nimbeat-dropbox://1/id%3A$p", p, f.second.size.toLong(), f.first) }, emptyList())
        override suspend fun <T> open(file: SourceFile, block: suspend (RangeReader) -> T): T {
            val d = files.getValue(file.path).second
            return block(RangeReader(d.size.toLong()) { o, l -> d.copyOfRange(o.toInt(), (o + l).toInt()) })
        }
        override suspend fun image(file: SourceFile, max: Int): ByteArray? = null
    }

    @Test fun downloadsArePreferredAndGoStaleWhenTheFileChanges() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val db = Room.inMemoryDatabaseBuilder(context, LibraryDatabase::class.java).allowMainThreadQueries().build()
        val dao = db.dao()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val dir = File(context.filesDir, "offline-test").apply { deleteRecursively() }
        try {
            val id = dao.insertSource(SourceEntity(kind = SourceKind.DROPBOX, name = "Dropbox", root = "/M", account = "a"))
            val files = mutableMapOf(
                "A/B/01.flac" to ("r1" to flac("TITLE=Uno", "ARTIST=A", "ALBUM=B", "TRACKNUMBER=1")),
                "A/B/02.flac" to ("r1" to flac("TITLE=Dos", "ARTIST=A", "ALBUM=B", "TRACKNUMBER=2")),
            )
            Scanner(db, ArtStore(context)).scan(id, Fake(files)) {}
            val fetched = java.util.concurrent.atomic.AtomicInteger()
            val downloads = Downloads(dao, dir, StreamCache(context, File(context.cacheDir, "s-test"), 1L shl 30), scope) { s ->
                if (s.kind == SourceKind.DROPBOX) { inst, target -> fetched.incrementAndGet(); target.writeBytes(ByteArray(1000) { 1 }) } else null
            }
            val album = dao.albums().first().single()
            val tracks = dao.albumTracks(album.id).first()
            downloads.enqueue(tracks).join()
            withTimeout(20_000) { while (dao.offlineTrackIds().first().size < 2) delay(20) }
            assertEquals(2, fetched.get())
            assertEquals(2, dao.offlineUsage().first().files)
            // otra vez: ya están, no se baja nada
            downloads.enqueue(tracks).join()
            delay(200)
            assertEquals(2, fetched.get())

            // Al reproducir se usa la descarga (un archivo del teléfono), no la nube.
            val library = Library(context, "clave", MemoryCredentials())
            try {
                val p = playablesWith(library, db, tracks)
                assertTrue(p.all { Uri.parse(it).scheme == "file" })
                // Si el archivo cambia en Dropbox, la descarga queda vieja y se vuelve a la nube.
                files["A/B/01.flac"] = "r2" to flac("TITLE=Uno (nuevo)", "ARTIST=A", "ALBUM=B", "TRACKNUMBER=1")
                Scanner(db, ArtStore(context)).scan(id, Fake(files)) {}
                val after = playablesWith(library, db, dao.albumTracks(album.id).first())
                assertEquals(1, after.count { Uri.parse(it).scheme == "nimbeat-dropbox" })
                assertEquals(1, dao.offlineTrackIds().first().size)
                // Quitar la descarga borra los archivos.
                downloads.remove(dao.albumTracks(album.id).first()).join()
                assertEquals(0, dao.offlineUsage().first().files)
                assertEquals(0, dir.listFiles()!!.size)
            } finally {
                library.db.close()
            }
        } finally {
            scope.cancel()
            db.close()
        }
    }

    /** D-141: la cola se guarda; si la app se cierra, al volver sigue. Detener vacía lo que esperaba. */
    @Test fun queueSurvivesRestartAndCanBeCancelled() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val db = Room.inMemoryDatabaseBuilder(context, LibraryDatabase::class.java).allowMainThreadQueries().build()
        val dao = db.dao()
        val dir = File(context.filesDir, "offline-q").apply { deleteRecursively() }
        File(context.filesDir, "offline-q-queue.txt").delete()
        val first = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val second = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        try {
            val id = dao.insertSource(SourceEntity(kind = SourceKind.DROPBOX, name = "Dropbox", root = "/M", account = "a"))
            val files = (1..4).associate { n -> "A/B/0$n.flac" to ("r1" to flac("TITLE=T$n", "ARTIST=A", "ALBUM=B", "TRACKNUMBER=$n")) }
            Scanner(db, ArtStore(context)).scan(id, Fake(files)) {}
            val tracks = dao.albumTracks(dao.albums().first().single().id).first()
            val cache = StreamCache(context, File(context.cacheDir, "s-q"), 1L shl 30)
            // Primera vez: la red no responde (se queda esperando) y la app "se cierra".
            val stuck = Downloads(dao, dir, cache, first) { s -> if (s.kind == SourceKind.DROPBOX) { _, _ -> delay(60_000) } else null }
            stuck.enqueue(tracks).join()
            withTimeout(20_000) { while (stuck.state.value.queued < 4) delay(20) }
            // La app se cierra del todo antes de volver a abrirla (antes, la carrera dependía de la máquina).
            first.coroutineContext.job.cancelAndJoin()
            // Al volver a abrir: sigue con las 4.
            // Contador atómico: las descargas corren en paralelo en varios hilos de IO, y un `Int` con `++` pierde cuentas.
            val fetched = java.util.concurrent.atomic.AtomicInteger()
            val again = Downloads(dao, dir, cache, second) { s -> if (s.kind == SourceKind.DROPBOX) { _, t -> fetched.incrementAndGet(); t.writeBytes(ByteArray(10)) } else null }
            withTimeout(20_000) { while (dao.offlineTrackIds().first().size < 4) delay(20) }
            assertEquals(4, fetched.get())
            withTimeout(20_000) { while (again.state.value.active) delay(20) }
            // Detener: lo que esperaba no se baja.
            run {
                val slow = CoroutineScope(SupervisorJob() + Dispatchers.IO)
                val d = Downloads(dao, File(context.filesDir, "offline-q2").apply { deleteRecursively() }, cache, slow) { s ->
                    if (s.kind == SourceKind.DROPBOX) { _, t -> delay(300); t.writeBytes(ByteArray(10)) } else null
                }
                d.remove(tracks).join()
                d.enqueue(tracks).join()
                delay(50)
                d.cancelAll()
                withTimeout(20_000) { while (d.state.value.active) delay(20) }
                assertTrue(dao.offlineTrackIds().first().size <= 2)   // solo las dos que ya se estaban bajando
                slow.cancel()
            }
        } finally {
            second.cancel()
            db.close()
        }
    }

    /** D-148: qué se convierte en cada calidad (lo que ya tiene pérdida nunca; MQA ni Tidal CD en Intermedia). */
    @Test fun whatGetsConverted() {
        val d = SourceKind.DROPBOX
        assertEquals(null, Downloads.convertFor("FLAC", 96000, 24, d, DownloadQuality.MAX, false))
        assertEquals(null, Downloads.convertFor("MP3", 44100, 0, d, DownloadQuality.LOW, false))
        assertEquals(null, Downloads.convertFor("AAC", 44100, 0, d, DownloadQuality.MID, false))
        assertEquals(null, Downloads.convertFor("FLAC", 44100, 16, d, DownloadQuality.MID, false))
        assertEquals(DownloadQuality.MID, Downloads.convertFor("FLAC", 96000, 24, d, DownloadQuality.MID, false))
        assertEquals(DownloadQuality.MID, Downloads.convertFor("WAV", 44100, 16, d, DownloadQuality.MID, false))
        assertEquals(DownloadQuality.MID, Downloads.convertFor("DSF", 2822400, 1, d, DownloadQuality.MID, false))
        assertEquals(null, Downloads.convertFor("FLAC", 44100, 24, d, DownloadQuality.MID, true))           // MQA queda
        assertEquals(DownloadQuality.LOW, Downloads.convertFor("FLAC", 44100, 24, d, DownloadQuality.LOW, true))
        assertEquals(null, Downloads.convertFor("FLAC", 44100, 16, SourceKind.TIDAL, DownloadQuality.MID, false))
        assertEquals(DownloadQuality.LOW, Downloads.convertFor("FLAC", 44100, 16, SourceKind.TIDAL, DownloadQuality.LOW, false))
        assertEquals("hi_res_lossless", Downloads.tidalQualityFor(DownloadQuality.MAX).lowercase())
        assertEquals("lossless", Downloads.tidalQualityFor(DownloadQuality.LOW).lowercase())
    }

    /** D-148: descargar en Bajo espacio convierte; "Convertir lo descargado" baja de calidad sin red y sube volviendo a bajar. */
    @Test fun qualitiesConvertAndReplace() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val db = Room.inMemoryDatabaseBuilder(context, LibraryDatabase::class.java).allowMainThreadQueries().build()
        val dao = db.dao()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val dir = File(context.filesDir, "offline-qual").apply { deleteRecursively() }
        File(context.filesDir, "offline-qual-queue.txt").delete()
        try {
            val id = dao.insertSource(SourceEntity(kind = SourceKind.DROPBOX, name = "Dropbox", root = "/M", account = "a"))
            val files = (1..2).associate { n -> "A/B/0$n.flac" to ("r1" to flac("TITLE=T$n", "ARTIST=A", "ALBUM=B", "TRACKNUMBER=$n")) }
            Scanner(db, ArtStore(context)).scan(id, Fake(files)) {}
            val tracks = dao.albumTracks(dao.albums().first().single().id).first()
            val fetched = java.util.concurrent.atomic.AtomicInteger()
            val converted = mutableListOf<Pair<DownloadQuality, Map<String, String>>>()
            val downloads = Downloads(dao, dir, StreamCache(context, File(context.cacheDir, "s-qual"), 1L shl 30), scope) { s ->
                if (s.kind == SourceKind.DROPBOX) { _, t -> fetched.incrementAndGet(); t.writeBytes(ByteArray(10_000) { 1 }) } else null
            }
            downloads.converter = { AudioConverter { input, output, q, tags ->
                assertTrue(input.exists())
                converted += q to tags
                output.writeBytes(ByteArray(if (q == DownloadQuality.LOW) 1_000 else 5_000))
                if (q == DownloadQuality.LOW) "Opus 160" else "FLAC 16/48"
            } }
            // La estimación: Bajo espacio nunca más que Máxima (estos archivos de prueba son diminutos: queda igual).
            val max = downloads.estimate(tracks, DownloadQuality.MAX)
            val low = downloads.estimate(tracks, DownloadQuality.LOW)
            assertEquals(2, max.tracks)
            assertTrue("${low.bytes} <= ${max.bytes}", low.bytes <= max.bytes)
            // Con una canción real (200 s en FLAC 24/96 de 60 MB): Intermedia ~21 MB, Bajo espacio ~4 MB.
            val real = dao.instancesOf(tracks[0].id).single().copy(size = 60_000_000, sampleRate = 96000, bitDepth = 24, durationMs = 200_000)
            assertEquals(60_000_000L, Downloads.estimateOf(real, SourceKind.DROPBOX, DownloadQuality.MAX, false))
            assertEquals(21_250_000L, Downloads.estimateOf(real, SourceKind.DROPBOX, DownloadQuality.MID, false))
            assertEquals(4_125_000L, Downloads.estimateOf(real, SourceKind.DROPBOX, DownloadQuality.LOW, false))

            downloads.enqueue(tracks, DownloadQuality.LOW).join()
            withTimeout(20_000) { while (dao.offlineTrackIds().first().size < 2 || downloads.state.value.active) delay(20) }
            var offline = dao.allOffline()
            assertEquals(2, fetched.get())
            assertTrue(offline.all { it.quality == "low" && it.format == "Opus 160" && it.path.endsWith(".opus") && File(it.path).length() == 1_000L })
            assertEquals("T1", converted.first { it.second["TRACKNUMBER"] == "1" }.second["TITLE"])
            assertEquals(2, dir.listFiles()!!.size)   // sin restos del original
            assertEquals(2, downloads.estimate(tracks, DownloadQuality.MAX).already)

            // Subir a Máxima: hay que volver a bajar el original.
            downloads.convertAll(DownloadQuality.MAX).join()
            withTimeout(20_000) { while (dao.allOffline().any { it.quality != "max" } || downloads.state.value.active) delay(20) }
            offline = dao.allOffline()
            assertEquals(4, fetched.get())
            assertTrue(offline.all { it.path.endsWith(".flac") && File(it.path).length() == 10_000L })
            assertEquals(2, dir.listFiles()!!.size)

            // Bajar a Intermedia: estos FLAC ya son 16/44,1, quedan igual (solo cambia la anotación, sin red).
            val before = converted.size
            downloads.convertAll(DownloadQuality.MID).join()
            withTimeout(20_000) { while (dao.allOffline().any { it.quality != "mid" } || downloads.state.value.active) delay(20) }
            assertEquals(4, fetched.get())
            assertEquals(before, converted.size)
            assertTrue(dao.allOffline().all { File(it.path).length() == 10_000L })
            // Y a Bajo espacio: se convierte lo que ya está, sin red.
            downloads.convertAll(DownloadQuality.LOW).join()
            withTimeout(20_000) { while (dao.allOffline().any { it.quality != "low" } || downloads.state.value.active) delay(20) }
            assertEquals(4, fetched.get())
            assertEquals(before + 2, converted.size)
            assertTrue(dao.allOffline().all { it.format == "Opus 160" && File(it.path).length() == 1_000L })
            assertEquals(2, dir.listFiles()!!.size)

            // Sin conversor (no debería pasar en la app): queda el original, como Máxima.
            downloads.converter = { null }
            downloads.remove(tracks).join()
            downloads.enqueue(tracks, DownloadQuality.LOW).join()
            withTimeout(20_000) { while (dao.offlineTrackIds().first().size < 2 || downloads.state.value.active) delay(20) }
            assertTrue(dao.allOffline().all { it.quality == "max" && it.path.endsWith(".flac") && !it.path.contains(".src.") })
        } finally {
            scope.cancel()
            db.close()
        }
    }

    /** D-148: lo de Tidal se borra al cerrar sesión y se revalida cada 30 días. */
    @Test fun tidalDownloadsAreRevalidatedAndRemoved() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val db = Room.inMemoryDatabaseBuilder(context, LibraryDatabase::class.java).allowMainThreadQueries().build()
        val dao = db.dao()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val dir = File(context.filesDir, "offline-tidal").apply { deleteRecursively() }
        File(context.filesDir, "offline-tidal-queue.txt").delete()
        try {
            val id = dao.insertSource(SourceEntity(kind = SourceKind.TIDAL, name = "Tidal", root = "", account = "t"))
            val files = (1..3).associate { n -> "A/B/0$n.flac" to ("r1" to flac("TITLE=T$n", "ARTIST=A", "ALBUM=B", "TRACKNUMBER=$n")) }
            Scanner(db, ArtStore(context)).scan(id, Fake(files)) {}
            val tracks = dao.albumTracks(dao.albums().first().single().id).first()
            val downloads = Downloads(dao, dir, StreamCache(context, File(context.cacheDir, "s-tidal"), 1L shl 30), scope) { null }
            var active = 0
            var most = 0
            val asked = mutableListOf<String>()
            downloads.tidal = { { _, quality, target ->
                synchronized(this@OfflineTest) { active++; most = maxOf(most, active) }
                delay(100)
                asked += quality
                val f = target("flac").apply { writeBytes(ByteArray(100)) }
                synchronized(this@OfflineTest) { active-- }
                f to "FLAC 24/96"
            } }
            downloads.enqueue(tracks, DownloadQuality.MAX).join()
            withTimeout(20_000) { while (dao.offlineTrackIds().first().size < 3 || downloads.state.value.active) delay(20) }
            assertEquals(1, most)                                         // de a una
            assertTrue(asked.all { it.equals("HI_RES_LOSSLESS", true) })
            assertTrue(dao.allOffline().all { it.format == "FLAC 24/96" })

            // Revalidar: nada tiene 30 días todavía.
            var checks = 0
            downloads.revalidate(SourceKind.TIDAL, 30L * 24 * 3600 * 1000) { checks++; false }
            assertEquals(0, checks)
            // Con edad cero: una ya no está en Tidal (se borra), otra sí (se renueva), otra no se pudo saber.
            val ids = dao.allOffline().map { it.instanceId }.sorted()
            downloads.revalidate(SourceKind.TIDAL, 0) { inst -> when (inst.id) { ids[0] -> false; ids[1] -> true; else -> null } }
            val left = dao.allOffline().associateBy { it.instanceId }
            assertEquals(setOf(ids[1], ids[2]), left.keys)
            assertTrue(left.getValue(ids[1]).checkedAt > 0 && left.getValue(ids[2]).checkedAt == 0L)

            // Cerrar sesión: se borra todo lo de Tidal.
            downloads.removeKind(SourceKind.TIDAL).join()
            assertEquals(0, dao.allOffline().size)
            assertEquals(0, dir.listFiles()!!.size)
        } finally {
            scope.cancel()
            db.close()
        }
    }

    /** Library.playables sobre la base de la prueba (Library tiene la suya). */
    private suspend fun playablesWith(library: Library, db: LibraryDatabase, tracks: List<app.nimbeat.library.db.TrackEntity>): List<String> =
        library.playablesFrom(db.dao(), tracks).map { it.uri }

    /** D-289: lo que no llegó entero no queda en el disco, y la descarga anterior sigue sirviendo. */
    @Test fun aFailedDownloadKeepsThePreviousOne() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val dir = File(context.filesDir, "publish-test").apply { deleteRecursively() }
        val target = File(dir, "a.flac")
        publish(target) { it.writeText("entera") }
        assertEquals("entera", target.readText())
        for (bad in listOf<(File) -> Unit>({ it.writeText("a medias"); throw java.io.IOException("se cortó") }, { it.writeText("corta") }, { })) {
            try { publish(target, atLeast = 100) { bad(it) }; org.junit.Assert.fail() } catch (e: java.io.IOException) { }
            assertEquals("entera", target.readText())
            assertEquals(listOf("a.flac"), dir.list()!!.toList())
        }
    }

    /** D-289: una conversión que falla cuenta como fallida; una cancelada (se cierra la app) sigue en la cola. */
    @Test fun failedAndCancelledConversions() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val db = Room.inMemoryDatabaseBuilder(context, LibraryDatabase::class.java).allowMainThreadQueries().build()
        val dao = db.dao()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val dir = File(context.filesDir, "offline-conv").apply { deleteRecursively() }
        val queue = File(context.filesDir, "offline-conv-queue.txt").apply { delete() }
        try {
            val id = dao.insertSource(SourceEntity(kind = SourceKind.DROPBOX, name = "Dropbox", root = "/M", account = "a"))
            Scanner(db, ArtStore(context)).scan(id, Fake(mapOf("A/B/01.flac" to ("r1" to flac("TITLE=T1", "ARTIST=A", "ALBUM=B", "TRACKNUMBER=1"))))) {}
            val tracks = dao.albumTracks(dao.albums().first().single().id).first()
            val downloads = Downloads(dao, dir, StreamCache(context, File(context.cacheDir, "s-conv"), 1L shl 30), scope) { _ -> { _, t -> t.writeBytes(ByteArray(10_000)) } }
            downloads.converter = { AudioConverter { _, output, _, _ -> output.writeBytes(ByteArray(10)); throw java.io.IOException("El archivo está incompleto") } }
            downloads.enqueue(tracks, DownloadQuality.LOW).join()
            withTimeout(20_000) { while (downloads.state.value.active || downloads.state.value.failed == 0) delay(20) }
            assertEquals("El archivo está incompleto", downloads.state.value.lastError)
            assertEquals(0, dao.offlineTrackIds().first().size)
            assertEquals(emptyList<String>(), dir.list()!!.toList())
            assertEquals("", queue.readText())
            // Ahora se cierra la app a mitad de la conversión.
            val converting = kotlinx.coroutines.CompletableDeferred<Unit>()
            downloads.converter = { AudioConverter { _, output, _, _ -> output.writeBytes(ByteArray(10)); converting.complete(Unit); kotlinx.coroutines.awaitCancellation() } }
            downloads.enqueue(tracks, DownloadQuality.LOW).join()
            converting.await()
            scope.coroutineContext.job.cancelAndJoin()
            assertEquals(1, downloads.state.value.failed)
            assertTrue(queue.readText().endsWith(" low 0"))
            assertEquals(emptyList<String>(), dir.list()!!.toList())
        } finally {
            scope.cancel()
            db.close()
        }
    }
}
