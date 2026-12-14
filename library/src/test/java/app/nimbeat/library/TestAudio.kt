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

