package app.nimbeat.ui

import androidx.compose.ui.graphics.vector.ImageVector

/**
 * Íconos de transporte. Play, pausa, anterior y siguiente son los trazados del prototipo (iconos.json); Stop es uno
 * de los 18 iconos propios redibujados con trazo 1,8 (F2).
 */
object TransportIcons {
    val Play = FidelityIconVectors.play
    val Pause = FidelityIconVectors.pause
    val Next = FidelityIconVectors.next
    val Previous = FidelityIconVectors.prev
    val Stop = FidelityAppIcons.stop
}

/**
 * Nombres de la app para los íconos de línea (D-121, F2).
 *
 * Los 44 nombres del prototipo conservan su dibujo exacto (ver FidelityIconVectors, generado desde iconos.json).
 * Los 18 propios usan el mismo lenguaje de contorno, trazo 1,8 y extremos redondeados (FidelityAppIcons).
 */
object LineIcons {
    val Back = FidelityIconVectors.back
    val Cast = FidelityIconVectors.cast
    val Check = FidelityIconVectors.check
    val Chevron = FidelityIconVectors.chev
    val Close = FidelityIconVectors.x
    val Cloud = FidelityIconVectors.cloud
    val Dac = FidelityIconVectors.usb
    val Dice = FidelityAppIcons.dice
    val Disc = FidelityAppIcons.disc
    val Down = FidelityIconVectors.down
    val Download = FidelityIconVectors.download
    val DsdBars = FidelityAppIcons.dsdBars
    val Edit = FidelityAppIcons.edit
    val Eq = FidelityIconVectors.sliders
    val Folder = FidelityIconVectors.folder
    val Handle = FidelityIconVectors.drag
    val Heart = FidelityIconVectors.heart
    val HeartFilled = FidelityIconVectors.heartf
    val HiRes = FidelityAppIcons.hiRes
    val Home = FidelityIconVectors.home
    val Image = FidelityAppIcons.image
    val Library = FidelityIconVectors.lib
    val Link = FidelityIconVectors.link
    val Lock = FidelityIconVectors.lock
    val Lyrics = FidelityIconVectors.lyrics
    val Minus = FidelityAppIcons.minus
    val More = FidelityIconVectors.more
    val Network = FidelityAppIcons.network
    val Note = FidelityAppIcons.note
    val Phone = FidelityIconVectors.phone
    val Play = FidelityIconVectors.play
    val Playing = FidelityIconVectors.wave
    val Plus = FidelityIconVectors.plus
    val Queue = FidelityIconVectors.queue
    val Refresh = FidelityIconVectors.refresh
    val Repeat = FidelityIconVectors.repeat
    val RepeatOne = FidelityAppIcons.repeatOne
    val Search = FidelityIconVectors.search
    val Server = FidelityIconVectors.server
    val Settings = FidelityAppIcons.settings
    val Share = FidelityAppIcons.share
    val Shuffle = FidelityIconVectors.shuffle
    val Sort = FidelityAppIcons.sort
    val Speaker = FidelityAppIcons.speaker
    val Tidal = FidelityAppIcons.tidal
    val Unified = FidelityAppIcons.unified
    val Up = FidelityAppIcons.up
    val Volume = FidelityIconVectors.speaker
    val You = FidelityIconVectors.user

    // Nombres del prototipo que todavía no usaban las pantallas anteriores; quedan listos para F3–F12.
    val Filter = FidelityIconVectors.filter
    val Bluetooth = FidelityIconVectors.bt
    val Clock = FidelityIconVectors.clock
    val Info = FidelityIconVectors.info
    val Palette = FidelityIconVectors.palette
    val Wrench = FidelityIconVectors.wrench
    val Globe = FidelityIconVectors.globe
    val Play2 = FidelityIconVectors.play2
    val Trash = FidelityIconVectors.trash
}

/** El corazón lleno de Me gusta (D-127), con el trazado exacto del prototipo. */
val HeartFilled: ImageVector get() = LineIcons.HeartFilled
