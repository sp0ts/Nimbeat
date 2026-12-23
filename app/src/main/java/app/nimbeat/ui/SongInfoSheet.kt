package app.nimbeat.ui

import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.unit.dp
import app.nimbeat.R
import app.nimbeat.library.CopyDetails
import app.nimbeat.library.CopyMatch
import app.nimbeat.library.CopyReason
import app.nimbeat.library.Library
import app.nimbeat.library.SongDetails
import app.nimbeat.library.db.SourceKind
import app.nimbeat.library.tidal.TTrack
import app.nimbeat.library.tidal.TidalQuality
import app.nimbeat.player.Player
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Información de una canción (`SH.info`, D-144), desde ⋮ o al mantenerla presionada: una tarjeta por copia, la que suena
 * primero, y cómo se supo que son la misma. Debajo, lo que el prototipo no muestra: las etiquetas y los datos de cada copia.
 */
@Composable
internal fun SongInfoSheet(library: Library, start: SongDetails) {
    // La calidad de Tidal puede llegar después de abrir.
    val d by produceState(start, start) {
        if (start.copies.any { it.tidalQuality != null }) library.songDetailsChanges(start.track.id).collect { now -> now?.let { value = it } }
    }
    val t = d.track
    SheetTitle(t.title)
    val album = if (t.year > 0) "${t.album} (${t.year})" else t.album
    Text(listOfNotNull(t.artist, album, t.number.takeIf { it > 0 }?.let { str(R.string.info_track_n, it) }).filter { it.isNotBlank() }.joinToString(" · "),
        style = NbType.sub.tabular())
    // El rótulo queda a 4 de las tarjetas (`margin-bottom:-6px` sobre la separación de 10).
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Label(qty(R.plurals.info_n_copies, d.copies.size))
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) { d.copies.forEach { CopyCard(it) } }
    }
    if (d.copies.size > 1) Text(listOfNotNull(
        when (d.matchedBy) {
            CopyMatch.MUSICBRAINZ -> str(R.string.info_match_mb)
            CopyMatch.ISRC -> str(R.string.info_match_isrc)
            CopyMatch.TAGS -> str(R.string.info_match_tags)
            null -> null
        },
        when (d.reason) {
            CopyReason.BEST_QUALITY -> str(R.string.info_why_quality)
            CopyReason.ON_DEVICE -> str(R.string.info_why_device)
            CopyReason.ONLY_ONE -> str(R.string.info_why_only)
            CopyReason.SETTINGS -> str(R.string.info_why_settings)
            null -> str(R.string.lib_no_copy_plays) + "."
        },
    ).joinToString(" "), style = NbType.sub)
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Label(str(R.string.info_tags))
        InfoRow(str(R.string.info_album_artist), t.albumArtist)
        InfoRow(str(R.string.info_disc_track), listOf(t.disc, t.number).joinToString(" · ") { if (it > 0) "$it" else "—" })
        InfoRow(str(R.string.info_genre), t.genre)
        InfoRow(str(R.string.info_duration), t.durationMs.takeIf { it > 0 }?.let { Player.time(it / 1000.0) })
        InfoRow("ISRC", t.isrc)
        InfoRow("MusicBrainz", t.mbRecording)
        InfoRow(str(R.string.info_lyrics), d.lyrics?.let(::lyricsName))
        d.copies.forEach { c ->
            if (d.copies.size > 1) Text(copyName(c), style = NbType.secondary, color = Nb.ink, modifier = Modifier.padding(top = 6.dp))
            CopyExtras(c)
        }
    }
}

/** La misma hoja para una canción del catálogo de Tidal que no está en la biblioteca: lo que dice Tidal de ella (D-146). */
@Composable
internal fun CatalogSongSheet(t: TTrack) {
    SheetTitle(t.title)
    Text(listOfNotNull(t.artists.joinToString(", "), if ((t.year ?: 0) > 0) "${t.album} (${t.year})" else t.album,
        t.number.takeIf { it > 0 }?.let { str(R.string.info_track_n, it) }).filter { it.isNotBlank() }.joinToString(" · "), style = NbType.sub.tabular())
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Label(str(R.string.info_in_catalog))
        InfoCard {
            Text("Tidal", style = NbType.optionTitle, color = Nb.ink)
            val quality = tidalQuality(t.quality, t.hiRes)
            Text(listOf(quality.tier.label, quality.format, quality.detail.replace(",", ".")).filter { it.isNotEmpty() }.joinToString(" · "), style = NbType.sub.tabular())
            Text(str(R.string.info_tidal_id) + " " + t.id, style = NbType.sub.tabular())
            Text(str(if (t.streamable) R.string.info_streams else R.string.td_not_in_country), style = NbType.sub)
        }
    }
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Label(str(R.string.info_tags))
        InfoRow(str(R.string.info_album_artist), t.albumArtist)
        InfoRow(str(R.string.info_disc_track), listOf(t.disc, t.number).joinToString(" · ") { if (it > 0) "$it" else "—" })
        InfoRow(str(R.string.info_duration), t.durationSec.takeIf { it > 0 }?.let { Player.time(it.toDouble()) })
        InfoRow("ISRC", t.isrc)
        InfoRow(str(R.string.td_in_library), if (t.streamable) str(R.string.info_not_in_lib) else str(R.string.td_not_in_country))
    }
}

/** Rótulo de grupo (`.glab`). */
@Composable
private fun Label(text: String) = Text(text.uppercase(), style = NbType.overline, color = Nb.muted,
    modifier = Modifier.padding(start = 6.dp, end = 6.dp, top = 6.dp).semantics { heading() })

/** Tarjeta con los datos de una copia (`.card`), separados 2. */
@Composable
private fun InfoCard(content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit) {
    val shape = RoundedCornerShape(22.dp)
    Column(Modifier.fillMaxWidth().background(Nb.glass, shape).border(1.dp, Nb.glassLine, shape).padding(horizontal = 15.dp, vertical = 13.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp), content = content)
}

@Composable
private fun CopyCard(c: CopyDetails) {
    val path = NbType.sub.copy(lineBreak = LineBreak.Simple)
    InfoCard {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(copyName(c), style = NbType.optionTitle, color = Nb.ink, modifier = Modifier.weight(1f))
            if (c.plays) Box(Modifier.height(26.dp).background(Nb.okBg, RoundedCornerShape(13.dp)).padding(horizontal = 13.dp), contentAlignment = Alignment.Center) {
                Text(str(R.string.info_plays_this), style = NbType.chip, color = Nb.good, maxLines = 1)
            }
        }
        copyAudio(c).takeIf { it.isNotEmpty() }?.let { Text(it, style = NbType.sub.tabular()) }
        val where = copyPath(c)
        // TalkBack y la búsqueda de texto reciben la ruta sin los puntos de corte.
        Text(breakAnywhere(where), style = path, modifier = Modifier.clearAndSetSemantics { text = AnnotatedString(where) })
        val state = when {
            c.sourceKind == SourceKind.LOCAL -> str(R.string.lib_group_phone)
            c.offline -> str(R.string.np_downloaded) + c.offlineNote.takeIf { it.isNotEmpty() }?.let { " · " + offlineNoteLabel(it) }.orEmpty()
            else -> str(R.string.info_streams)
        }
        Text(state + if (c.blocked) str(R.string.cr_dot_blocked) else "", style = NbType.sub)
    }
}

/** Lo demás que se sabe de una copia. */
@Composable
private fun CopyExtras(c: CopyDetails) {
    val i = c.instance
    if (c.sourceKind == SourceKind.TIDAL) InfoRow(str(R.string.info_requested_quality), c.tidalQuality?.requested?.let(TidalQuality::label))
    else InfoRow(str(R.string.info_format), listOfNotNull(i.format.ifBlank { null }, channels(i.channels)).joinToString(" · "))
    c.analysis?.takeIf { it.mqa >= 2 }?.let { a ->
        InfoRow("MQA", (if (a.mqaStudio) "MQA Studio" else "MQA") + (if (a.mqaRate > 0) str(R.string.info_mqa_original, rate(a.mqaRate)) else ""))
    }
    if (i.fromPath) InfoRow(str(R.string.info_data), str(R.string.info_from_path))
    InfoRow(str(R.string.info_added), SimpleDateFormat("d MMM yyyy, HH:mm", UiText.locale).format(Date(i.scannedAt)))
}

/** El nombre corto de la fuente, igual que en las copias del álbum. */
internal fun copyName(c: CopyDetails): String = when {
    c.sourceLabel != null -> c.sourceLabel!!
    c.sourceKind == SourceKind.LOCAL -> str(R.string.np_phone)
    c.sourceKind == SourceKind.DROPBOX -> "Dropbox"
    c.sourceKind == SourceKind.TIDAL -> "Tidal"
    else -> c.sourceName.substringBefore(" · ")
}

/** «FLAC · 24-bit / 96 kHz · 4,608 kbps · 38.2 MB». */
internal fun copyAudio(c: CopyDetails): String {
    val i = c.instance
    if (c.sourceKind == SourceKind.TIDAL) {
        val audio = c.tidalQuality?.actual ?: return ""
        return listOfNotNull(audio.codec.ifBlank { null }, depthAndRate(audio.bitDepth, audio.sampleRate),
            audio.averageKbps.takeIf { it > 0 }?.let { (if (audio.estimatedAverage) "≈" else "") + thousands(it) + " kbps" }).joinToString(" · ")
    }
    val dsd = i.format == "DSF" || i.format == "DFF"
    return listOfNotNull(i.format.ifBlank { null }, if (dsd) i.sampleRate.takeIf { it > 0 }?.let(::rate) else depthAndRate(i.bitDepth, i.sampleRate),
        i.bitrateKbps.takeIf { it > 0 }?.let { thousands(it) + " kbps" }, i.size.takeIf { it > 0 }?.let(::fileSize)).joinToString(" · ")
}

private fun depthAndRate(bits: Int, hz: Int): String? =
    listOfNotNull(bits.takeIf { it > 0 }?.let { "$it-bit" }, hz.takeIf { it > 0 }?.let(::rate)).joinToString(" / ").ifEmpty { null }

private fun fileSize(b: Long): String {
    val mb = b / (1024.0 * 1024)
    return if (mb >= 1024) "%.1f GB".format(Locale.ROOT, mb / 1024) else "%.1f MB".format(Locale.ROOT, mb)
}

/** Dónde está el archivo: «Personal account · /Music/…/01.flac», «smb://nas.local/music/…/01.flac». */
internal fun copyPath(c: CopyDetails): String {
    val path = c.instance.path
    val within = { root: String -> if (path.startsWith("/")) path else root.trimEnd('/') + "/" + path }
    return when (c.sourceKind) {
        SourceKind.TIDAL -> str(R.string.info_tidal_id) + " " + c.instance.location
        SourceKind.LOCAL -> within(phoneFolder(c.sourceRoot))
        SourceKind.DROPBOX -> listOf(dropboxAccount(c.sourceName, c.sourceAccount), within(c.sourceRoot)).filter { it.isNotBlank() }.joinToString(" · ")
        in SourceKind.NETWORK -> within(c.sourceRoot)
        else -> path
    }
}

/** «Almacenamiento interno › Music»: la carpeta elegida, sin la dirección interna de Android. */
internal fun phoneFolder(root: String): String {
    val id = Uri.decode(root).substringAfterLast('/', "").let { last -> Uri.decode(root).substringAfterLast("/tree/", last) }
    val folder = id.substringAfter(':', "").ifEmpty { "/" }
    return str(if (id.startsWith("primary:")) R.string.src_internal else R.string.src_sd, folder)
}

/** El nombre de la cuenta. Dropbox guarda un identificador (`dbid:…`); el nombre de la persona va al inicio del de la fuente. */
internal fun dropboxAccount(name: String, account: String): String =
    if (account.startsWith("dbid:")) name.substringBefore(" · ", "") else account

/** Permite cortar la ruta en cualquier carácter (`word-break:break-all`), con un espacio de ancho cero entre ellos. */
private fun breakAnywhere(s: String): String = s.toCharArray().joinToString("\u200B")
