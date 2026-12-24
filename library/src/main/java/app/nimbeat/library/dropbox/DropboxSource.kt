package app.nimbeat.library.dropbox

import app.nimbeat.library.tr

import android.net.Uri
import android.util.AtomicFile
import app.nimbeat.library.scan.LibrarySource
import app.nimbeat.library.scan.Listing
import app.nimbeat.library.scan.Scanner
import app.nimbeat.library.scan.SourceFile
import app.nimbeat.library.tags.RangeReader
import kotlinx.coroutines.CancellationException
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.IOException

/**
 * Una carpeta de una cuenta de Dropbox (D-42, D-48). La primera vez lista todo; después solo pide los cambios desde
 * el cursor y los aplica al listado guardado en [store]. El escaneo compara revisiones y solo lee lo nuevo.
 */
class DropboxSource(
    private val sourceId: Long,
    root: String,
    private val client: DropboxClient,
    private val store: File,
) : LibrarySource {
    private val root = normalizeRoot(root)
    override val concurrency = 8
    private var readsAtStart = 0L
    private var bytesAtStart = 0L

    private class Saved(val root: String, var cursor: String, val files: HashMap<String, DropboxEntry>)

    override suspend fun list(onFound: (Int) -> Unit): Listing {
        readsAtStart = client.partialReads.get()
        bytesAtStart = client.partialBytes.get()
        val saved = load()?.takeIf { it.root == root.lowercase() && it.cursor.isNotBlank() }
        val state = try {
            if (saved != null) delta(saved, onFound) else full(onFound)
        } catch (_: DropboxCursorResetException) {
            full(onFound)
        } catch (e: DropboxPathNotFoundException) {
            throw Scanner.SourceFailure(tr("La carpeta ${root.ifEmpty { "/" }} ya no existe en Dropbox", "The folder ${root.ifEmpty { "/" }} no longer exists in Dropbox"), e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: DropboxAuthException) {
            throw Scanner.SourceFailure(RECONNECT, e)
        } catch (e: IOException) {
            if (e !is DropboxApiException) throw connectionLost(e)
            throw Scanner.SourceFailure(tr("No se pudo listar Dropbox: ${e.message}", "Couldn't list Dropbox: ${e.message}"), e)
        }
        save(state)
        val audio = ArrayList<SourceFile>()
        val images = ArrayList<SourceFile>()
        val depth = if (root.isEmpty()) 0 else root.count { it == '/' }
        for (e in state.files.values) {
            val rel = e.pathDisplay.split('/').drop(1 + depth).joinToString("/")
            val name = rel.substringAfterLast('/')
            if (rel.isEmpty() || name.startsWith(".")) continue
            val file = SourceFile(e.id, uriOf(sourceId, e.id), rel, e.size, e.rev)
            when (file.extension) {
                in LibrarySource.AUDIO -> audio += file
                in LibrarySource.IMAGES -> images += file
            }
        }
        onFound(audio.size)
        return Listing(audio, images)
    }

    private suspend fun full(onFound: (Int) -> Unit): Saved {
        val s = Saved(root.lowercase(), "", HashMap())
        var page = client.listFolder(root)
        while (true) {
            apply(s, page.entries)
            onFound(s.files.size)
            if (!page.hasMore) break
            page = client.listFolderContinue(page.cursor)
        }
        s.cursor = page.cursor
        return s
    }

    private suspend fun delta(s: Saved, onFound: (Int) -> Unit): Saved {
        var page = client.listFolderContinue(s.cursor)
        while (true) {
            apply(s, page.entries)
            onFound(s.files.size)
            s.cursor = page.cursor
            if (!page.hasMore) break
            page = client.listFolderContinue(page.cursor)
        }
        return s
    }

    private fun apply(s: Saved, entries: List<DropboxEntry>) {
        for (e in entries) {
            if (e.deleted) {
                // un borrado puede ser de una carpeta: se lleva todo lo de adentro
                s.files.remove(e.pathLower)
                val prefix = e.pathLower.trimEnd('/') + "/"
                s.files.keys.removeAll { it.startsWith(prefix) }
            } else if (e.id.isNotBlank()) {
                val ext = e.pathLower.substringAfterLast('/').substringAfterLast('.', "")
                if (ext in LibrarySource.AUDIO || ext in LibrarySource.IMAGES) s.files[e.pathLower] = e
            }
        }
    }

    override fun stats(): String {
        val reads = client.partialReads.get() - readsAtStart
        val mb = (client.partialBytes.get() - bytesAtStart) / (1024.0 * 1024.0)
        return "$reads lecturas a Dropbox, ${"%.0f".format(mb)} MB"
    }

    override suspend fun <T> open(file: SourceFile, block: suspend (RangeReader) -> T): T {
        val reader = RangeReader(file.size, maxBytes = 16L shl 20) { off, len -> fetch(file.location, off, len) }
        return block(reader)
    }

    override suspend fun image(file: SourceFile, max: Int): ByteArray? {
        if (file.size <= 0 || file.size > max) return null
        return try { fetch(file.location, 0, file.size.toInt()) } catch (e: Scanner.SourceFailure) { throw e } catch (_: IOException) { null }
    }

    /** Un archivo que ya no está (409) queda como ilegible; un problema de red o de cuenta detiene el escaneo para retomarlo después. */
    private suspend fun fetch(id: String, offset: Long, length: Int): ByteArray = try {
        client.download(id, offset, length)
    } catch (e: CancellationException) {
        throw e
    } catch (e: DropboxAuthException) {
        throw Scanner.SourceFailure(RECONNECT, e)
    } catch (e: DropboxApiException) {
        if (e.status == 409) throw e else throw Scanner.SourceFailure(tr("Dropbox respondió ${e.status}: ${e.summary}", "Dropbox answered ${e.status}: ${e.summary}"), e)
    } catch (e: IOException) {
        throw connectionLost(e)
    }

    private fun connectionLost(e: IOException) = Scanner.SourceFailure(
        tr("Se cortó la conexión con Dropbox. Actualiza para reintentar.", "The connection to Dropbox dropped. Refresh to try again."), e)

    // ------------------------------------------------------------ listado guardado

    private fun load(): Saved? = runCatching {
        if (!store.exists()) return null
        DataInputStream(AtomicFile(store).openRead().buffered()).use { inp ->
            if (inp.readInt() != MAGIC) return null
            val r = inp.readUTF()
            val cursor = inp.readUTF()
            val n = inp.readInt()
            val files = HashMap<String, DropboxEntry>(n * 2)
            repeat(n) {
                val e = DropboxEntry(false, inp.readUTF(), inp.readUTF(), inp.readUTF(), inp.readUTF(), inp.readLong())
                files[e.pathLower] = e
            }
            Saved(r, cursor, files)
        }
    }.getOrNull()

    private fun save(s: Saved) {
        store.parentFile?.mkdirs()
        val f = AtomicFile(store)
        val out = f.startWrite()
        try {
            DataOutputStream(out.buffered()).let { d ->
                d.writeInt(MAGIC); d.writeUTF(s.root); d.writeUTF(s.cursor); d.writeInt(s.files.size)
                for (e in s.files.values) { d.writeUTF(e.id); d.writeUTF(e.pathLower); d.writeUTF(e.pathDisplay); d.writeUTF(e.rev); d.writeLong(e.size) }
                d.flush()
            }
            f.finishWrite(out)
        } catch (e: IOException) {
            f.failWrite(out)
            throw e
        }
    }

    companion object {
        const val SCHEME = "nimbeat-dropbox"
        const val RECONNECT = "Dropbox pide volver a conectar la cuenta"
        private const val MAGIC = 0x4E44_4231   // "NDB1"

        /** "/Musica/Libreria/" o "Musica/Libreria" → "/Musica/Libreria"; todo Dropbox es "". */
        fun normalizeRoot(path: String): String = path.trim().trim('/').let { if (it.isEmpty()) "" else "/$it" }

        fun uriOf(sourceId: Long, id: String): String = Uri.Builder().scheme(SCHEME).authority(sourceId.toString()).appendPath(id).build().toString()
    }
}
