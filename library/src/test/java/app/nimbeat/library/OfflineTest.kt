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
import kotlinx.coroutines.flow.first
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
            var fetched = 0
            val downloads = Downloads(dao, dir, StreamCache(context, File(context.cacheDir, "s-test"), 1L shl 30), scope) { s ->
                if (s.kind == SourceKind.DROPBOX) { inst, target -> fetched++; target.writeBytes(ByteArray(1000) { 1 }) } else null
            }
            val album = dao.albums().first().single()
            val tracks = dao.albumTracks(album.id).first()
            downloads.enqueue(tracks).join()
            withTimeout(20_000) { while (dao.offlineTrackIds().first().size < 2) delay(20) }
            assertEquals(2, fetched)
            assertEquals(2, dao.offlineUsage().first().files)
            // otra vez: ya están, no se baja nada
            downloads.enqueue(tracks).join()
            delay(200)
            assertEquals(2, fetched)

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
            first.cancel()
            // Al volver a abrir: sigue con las 4.
            var fetched = 0
            val again = Downloads(dao, dir, cache, second) { s -> if (s.kind == SourceKind.DROPBOX) { _, t -> fetched++; t.writeBytes(ByteArray(10)) } else null }
            withTimeout(20_000) { while (dao.offlineTrackIds().first().size < 4) delay(20) }
            assertEquals(4, fetched)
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

    /** Library.playables sobre la base de la prueba (Library tiene la suya). */
    private suspend fun playablesWith(library: Library, db: LibraryDatabase, tracks: List<app.nimbeat.library.db.TrackEntity>): List<String> =
        library.playablesFrom(db.dao(), tracks).map { it.uri }
}
