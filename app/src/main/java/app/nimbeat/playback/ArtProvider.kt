package app.nimbeat.playback

import android.content.ContentProvider
import android.content.ContentValues
import android.database.Cursor
import android.net.Uri
import android.os.ParcelFileDescriptor
import app.nimbeat.BuildConfig
import java.io.File
import java.io.FileNotFoundException

/**
 * Las portadas para Android Auto (D-136): el auto pide las imágenes por content:// y las abre él. Solo entrega, de solo
 * lectura, archivos de las carpetas de portadas de Nimbeat; nada más del almacenamiento de la app.
 */
class ArtProvider : ContentProvider() {
    override fun onCreate() = true

    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
        if (mode != "r") throw SecurityException("Solo lectura")
        val segments = uri.pathSegments
        val folder = segments.dropLast(1).joinToString("/")
        val name = segments.lastOrNull().orEmpty()
        if (folder !in FOLDERS || name.isEmpty() || name.startsWith(".")) throw FileNotFoundException(uri.toString())
        val base = File(context!!.filesDir, folder).canonicalFile
        val file = File(base, name).canonicalFile
        if (file.parentFile != base || !file.isFile) throw FileNotFoundException(uri.toString())
        return ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
    }

    override fun getType(uri: Uri): String = "image/*"
    override fun query(uri: Uri, projection: Array<out String>?, selection: String?, selectionArgs: Array<out String>?, sortOrder: String?): Cursor? = null
    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?) = 0
    override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?) = 0

    companion object {
        const val AUTHORITY = BuildConfig.APPLICATION_ID + ".art"
        /** Portadas de álbumes, fotos de artistas e imágenes de playlists (propias, de Tidal y de los servidores). */
        val FOLDERS = setOf("art", "artists", "playlist_art", "tidal/playlist-images", "servers/playlist-images")
    }
}
