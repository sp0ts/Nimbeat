package app.nimbeat.library.scan

import app.nimbeat.library.tr

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import app.nimbeat.library.tags.RangeReader
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.FileInputStream
import java.io.IOException
import java.nio.ByteBuffer
import kotlin.coroutines.coroutineContext

/** Una carpeta del teléfono elegida con el selector de Android (SAF), con sus subcarpetas. */
class LocalFolderSource(private val context: Context, private val tree: Uri) : LibrarySource {
    override val concurrency = 2

    override suspend fun list(onFound: (Int) -> Unit): Listing = withContext(Dispatchers.IO) {
        val audio = ArrayList<SourceFile>()
        val images = ArrayList<SourceFile>()
        // Recorrido en anchura con una consulta por carpeta: mucho más rápido que DocumentFile.
        val pending = ArrayDeque<Pair<String, String>>()
        pending += DocumentsContract.getTreeDocumentId(tree) to ""
        val cols = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID, DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE, DocumentsContract.Document.COLUMN_SIZE,
            DocumentsContract.Document.COLUMN_LAST_MODIFIED,
        )
        while (pending.isNotEmpty()) {
            coroutineContext.ensureActive()
            val (docId, folder) = pending.removeFirst()
            val children = DocumentsContract.buildChildDocumentsUriUsingTree(tree, docId)
            val cursor = context.contentResolver.query(children, cols, null, null, null)
                ?: throw IOException(tr("Android no deja leer la carpeta (¿se quitó el permiso?)", "Android won't let us read the folder (was the permission removed?)"))
            cursor.use { c ->
                while (c.moveToNext()) {
                    val id = c.getString(0)
                    val name = c.getString(1) ?: continue
                    if (name.startsWith(".")) continue
                    val path = if (folder.isEmpty()) name else "$folder/$name"
                    if (c.getString(2) == DocumentsContract.Document.MIME_TYPE_DIR) {
                        pending += id to path
                        continue
                    }
                    val ext = name.substringAfterLast('.', "").lowercase()
                    val size = c.getLong(3)
                    val file = SourceFile(id, DocumentsContract.buildDocumentUriUsingTree(tree, id).toString(), path, size, "$size:${c.getLong(4)}")
                    when (ext) {
                        in LibrarySource.AUDIO -> { audio += file; if (audio.size % 50 == 0) onFound(audio.size) }
                        in LibrarySource.IMAGES -> images += file
                    }
                }
            }
        }
        onFound(audio.size)
        Listing(audio, images)
    }

    override suspend fun <T> open(file: SourceFile, block: suspend (RangeReader) -> T): T = withContext(Dispatchers.IO) {
        val pfd = context.contentResolver.openFileDescriptor(Uri.parse(file.uri), "r") ?: throw IOException(tr("No se pudo abrir ${file.path}", "Couldn't open ${file.path}"))
        pfd.use {
            FileInputStream(it.fileDescriptor).channel.use { ch ->
                val size = ch.size()
                // En el disco no hay que ahorrar descargas: el tope solo evita leer archivos enteros por error.
                val reader = RangeReader(size, maxBytes = 64L shl 20) { off, len ->
                    val buf = ByteBuffer.allocate(len)
                    var at = off
                    while (buf.hasRemaining()) { val n = ch.read(buf, at); if (n < 0) break; at += n }
                    buf.array().copyOf(buf.position())
                }
                block(reader)
            }
        }
    }

    override suspend fun image(file: SourceFile, max: Int): ByteArray? = withContext(Dispatchers.IO) {
        if (file.size > max) return@withContext null
        runCatching { context.contentResolver.openInputStream(Uri.parse(file.uri))?.use { it.readBytes() } }.getOrNull()
    }
}
