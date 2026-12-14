package app.nimbeat.library

import java.io.ByteArrayOutputStream
import java.io.DataOutputStream

/** Un FLAC mínimo (STREAMINFO + comentarios Vorbis) para las pruebas, sin audio de verdad. */
internal fun flac(vararg fields: String, seconds: Int = 200): ByteArray {
    val out = ByteArrayOutputStream()
    DataOutputStream(out).apply {
        writeBytes("fLaC")
        write(0); write(0); write(0); write(34)
        writeShort(4096); writeShort(4096); write(ByteArray(6))
        writeLong((44100L shl 44) or (1L shl 41) or (15L shl 36) or (44100L * seconds))
        write(ByteArray(16))
        val c = ByteArrayOutputStream()
        DataOutputStream(c).apply {
            fun le32(v: Int) { write(v and 0xFF); write(v shr 8 and 0xFF); write(v shr 16 and 0xFF); write(v shr 24 and 0xFF) }
            le32(0); le32(fields.size)
            fields.forEach { val b = it.toByteArray(Charsets.UTF_8); le32(b.size); write(b) }
        }
        val comment = c.toByteArray()
        write(0x84); write(comment.size shr 16); write(comment.size shr 8 and 0xFF); write(comment.size and 0xFF)
        write(comment)
        write(ByteArray(100))
    }
    return out.toByteArray()
}


/** FLAC como lo dejan los editores comunes: STREAMINFO, comentarios, portada incrustada de [pictureBytes] y relleno. */
internal fun flacWithPicture(pictureBytes: Int, vararg fields: String): ByteArray {
    val out = ByteArrayOutputStream()
    DataOutputStream(out).apply {
        fun header(last: Boolean, type: Int, len: Int) { write((if (last) 0x80 else 0) or type); write(len shr 16); write(len shr 8 and 0xFF); write(len and 0xFF) }
        writeBytes("fLaC")
        header(false, 0, 34)
        writeShort(4096); writeShort(4096); write(ByteArray(6))
        writeLong((44100L shl 44) or (1L shl 41) or (15L shl 36) or (44100L * 200)); write(ByteArray(16))
        val c = ByteArrayOutputStream()
        DataOutputStream(c).apply {
            fun le32(v: Int) { write(v and 0xFF); write(v shr 8 and 0xFF); write(v shr 16 and 0xFF); write(v shr 24 and 0xFF) }
            le32(0); le32(fields.size); fields.forEach { val b = it.toByteArray(Charsets.UTF_8); le32(b.size); write(b) }
        }
        header(false, 4, c.size()); write(c.toByteArray())
        val mime = "image/jpeg".toByteArray()
        val pic = ByteArrayOutputStream()
        DataOutputStream(pic).apply {
            writeInt(3); writeInt(mime.size); write(mime); writeInt(0); writeInt(500); writeInt(500); writeInt(24); writeInt(0)
            writeInt(pictureBytes); write(ByteArray(pictureBytes) { 0x55 })
        }
        header(false, 6, pic.size()); write(pic.toByteArray())
        header(true, 1, 8192); write(ByteArray(8192))
        write(ByteArray(4096))   // "audio"
    }
    return out.toByteArray()
}
