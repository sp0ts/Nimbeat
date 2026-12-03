package app.nimbeat.player

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract

/** Lista los archivos de audio de una carpeta elegida con el selector de Android (SAF), con sus subcarpetas. */
object FolderScanner {
    private val audio = setOf(
        "flac", "wav", "w64", "aif", "aiff", "aifc", "caf", "ape", "wv", "tta",
        "mp3", "aac", "m4a", "mp4", "opus", "ogg", "oga", "mka", "dsf", "dff",
    )
    private const val MAX_FILES = 10_000
    private const val MAX_DEPTH = 8

    fun scan(context: Context, tree: Uri): List<Player.Track> {
        val out = ArrayList<Player.Track>()
        val root = DocumentsContract.getTreeDocumentId(tree)
        walk(context, tree, root, "", 0, out)
        return out.sortedWith { a, b ->
            val f = natural(a.folder, b.folder)
            if (f != 0) f else natural(a.name, b.name)
        }
    }

    private fun walk(context: Context, tree: Uri, docId: String, folder: String, depth: Int, out: MutableList<Player.Track>) {
        if (depth > MAX_DEPTH || out.size >= MAX_FILES) return
        val children = DocumentsContract.buildChildDocumentsUriUsingTree(tree, docId)
        val cols = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE,
        )
        val dirs = ArrayList<Pair<String, String>>()
        runCatching {
            context.contentResolver.query(children, cols, null, null, null)?.use { c ->
                while (c.moveToNext() && out.size < MAX_FILES) {
                    val id = c.getString(0)
                    val name = c.getString(1) ?: continue
                    if (c.getString(2) == DocumentsContract.Document.MIME_TYPE_DIR) {
                        if (!name.startsWith(".")) dirs += id to name
                    } else if (name.substringAfterLast('.', "").lowercase() in audio) {
                        out += Player.Track(DocumentsContract.buildDocumentUriUsingTree(tree, id), name, folder)
                    }
                }
            }
        }
        for ((id, name) in dirs) walk(context, tree, id, if (folder.isEmpty()) name else "$folder/$name", depth + 1, out)
    }

    /** Orden natural: "2 - B" va antes que "10 - A". */
    fun natural(a: String, b: String): Int {
        var i = 0
        var j = 0
        while (i < a.length && j < b.length) {
            val ca = a[i]
            val cb = b[j]
            if (ca.isDigit() && cb.isDigit()) {
                val si = i; while (i < a.length && a[i].isDigit()) i++
                val sj = j; while (j < b.length && b[j].isDigit()) j++
                val na = a.substring(si, i).trimStart('0')
                val nb = b.substring(sj, j).trimStart('0')
                if (na.length != nb.length) return na.length - nb.length
                val c = na.compareTo(nb)
                if (c != 0) return c
            } else {
                val c = ca.lowercaseChar().compareTo(cb.lowercaseChar())
                if (c != 0) return c
                i++; j++
            }
        }
        return (a.length - i) - (b.length - j)
    }
}
