package app.nimbeat.ui

import app.nimbeat.R
import app.nimbeat.library.CopyMode
import app.nimbeat.library.DownloadQuality
import app.nimbeat.library.tidal.TidalQuality

/*
 * Los nombres que la biblioteca da a sus opciones, en el idioma de la interfaz. La biblioteca no tiene recursos: guarda
 * y compara por clave, y la app los nombra aquí.
 */

internal val CopyMode.uiLabel: String get() = str(when (this) {
    CopyMode.SETTINGS -> R.string.copy_settings
    CopyMode.DEVICE -> R.string.copy_device
    CopyMode.QUALITY -> R.string.copy_quality
    CopyMode.SAVE_DATA -> R.string.copy_save_data
    CopyMode.DEVICE_ONLY -> R.string.copy_device_only
    CopyMode.ORDER -> R.string.copy_order
})

internal val CopyMode.uiDetail: String get() = str(when (this) {
    CopyMode.SETTINGS -> R.string.copy_settings_detail
    CopyMode.DEVICE -> R.string.copy_device_detail
    CopyMode.QUALITY -> R.string.copy_quality_detail
    CopyMode.SAVE_DATA -> R.string.copy_save_data_detail
    CopyMode.DEVICE_ONLY -> R.string.copy_device_only_detail
    CopyMode.ORDER -> R.string.copy_order_detail
})

internal val DownloadQuality.uiLabel: String get() = str(when (this) {
    DownloadQuality.MAX -> R.string.dlq_max
    DownloadQuality.MID -> R.string.dlq_mid
    DownloadQuality.LOW -> R.string.dlq_low
})

/** La nota de una descarga («Máxima», «Intermedia · FLAC 16/48») con la calidad en el idioma de la interfaz: se arma en español. */
internal fun offlineNoteLabel(note: String): String {
    val quality = DownloadQuality.entries.firstOrNull { note == it.label || note.startsWith(it.label + " · ") } ?: return note
    return quality.uiLabel + note.removePrefix(quality.label)
}

internal val DownloadQuality.uiDetail: String get() = str(when (this) {
    DownloadQuality.MAX -> R.string.dlq_max_detail
    DownloadQuality.MID -> R.string.dlq_mid_detail
    DownloadQuality.LOW -> R.string.dlq_low_detail
})

/** La calidad de Tidal ([TidalQuality]) con su nombre corto. */
internal fun tidalQualityLabel(q: String): String = when (q) {
    TidalQuality.LOSSLESS -> str(R.string.quality_cd)
    else -> TidalQuality.label(q)
}
