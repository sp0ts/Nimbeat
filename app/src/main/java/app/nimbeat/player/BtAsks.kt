package app.nimbeat.player

/**
 * Cuándo Nimbeat puede pedir solo el códec de unos audífonos (D-346). Pedirlo puede cortarles la conexión, y ese corte no puede traer
 * otro pedido, haya contestado Android o no:
 *
 * - Lo que ya se pidió en una conexión no se vuelve a pedir solo en ella.
 * - Un corte es del pedido si empieza mientras se pide o hasta [OURS_MS] después. No cuenta como otra conexión, salvo que dure más de
 *   [NEW_MS]: eso ya parece alguien que los apagó. Si dura más de [BLINK_MS], además, no se sabe si lo pedido quedó.
 * - Si [MOST_CUTS] pedidos seguidos los desconectan [LONG_MS] o más, se deja de pedir hasta que se vayan por su cuenta o lo pida la
 *   persona ([forget]). Es el tope para los cortes que duran más que lo anterior.
 *
 * [now]: milisegundos que no retroceden.
 */
internal class BtAsks(private val now: () -> Long) {
    /** Cómo volvieron unos audífonos: del corte breve de un pedido, de uno largo, o es otra conexión. */
    enum class Back { BLINK, LOST, NEW }

    private class Phones {
        var asked: BtCodecs.Config? = null   // lo último que se pidió en esta conexión
        var asking = false
        var watchFrom: Long? = null          // desde cuándo se cuentan los [OURS_MS]
        var goneAt: Long? = null
        var ours = false                     // el corte de ahora es del pedido
        var cut = false                      // el último pedido ya contó como uno que desconecta
        var cuts = 0
    }

    private val all = HashMap<String, Phones>()
    private fun of(key: String) = all.getOrPut(key) { Phones() }

    /** Si se puede pedir [want] sin que nadie lo toque. [once]: solo si no se pidió nada en esta conexión. */
    fun may(key: String, want: BtCodecs.Config, once: Boolean): Boolean = of(key).let { !gaveUp(key) && if (once) it.asked == null else it.asked != want }

    /** Los pedidos los desconectan una y otra vez: ya no se pide solo. */
    fun gaveUp(key: String): Boolean = of(key).cuts >= MOST_CUTS

    /** Lo último que se les pidió en esta conexión. */
    fun last(key: String): BtCodecs.Config? = of(key).asked

    fun begin(key: String, want: BtCodecs.Config): Unit = of(key).run {
        if (!cut) cuts = 0
        cut = false
        asked = want
        asking = true
    }

    /** [refused]: Android no llegó a mandarlo, así que se puede volver a intentar, salvo que igual se hayan ido. */
    fun end(key: String, refused: Boolean) = of(key).run {
        asking = false
        watchFrom = now()
        if (refused && goneAt == null) asked = null
    }

    fun gone(key: String) = of(key).run {
        goneAt = now()
        ours = asking || watchFrom?.let { now() - it <= OURS_MS } == true
    }

    /** Volvieron (null: no se habían ido). Si es otra conexión, lo pedido en la anterior ya no vale. */
    fun back(key: String): Back? {
        val p = of(key)
        val away = now() - (p.goneAt ?: return null)
        p.goneAt = null
        if (p.ours) {
            p.watchFrom = now()   // a veces se cortan más de una vez
            if (away >= LONG_MS && !p.cut) { p.cut = true; p.cuts++ }
            if (away <= NEW_MS) return if (away <= BLINK_MS) Back.BLINK else Back.LOST
        } else p.cuts = 0
        p.asked = null
        return Back.NEW
    }

    /** La persona lo pide, o cambió lo que quiere: se empieza de nuevo. */
    fun forget(key: String) = of(key).run { asked = null; cuts = 0; cut = false }

    companion object {
        const val OURS_MS = 10_000L
        const val BLINK_MS = 8_000L
        const val NEW_MS = 30_000L
        const val LONG_MS = 3_000L
        const val MOST_CUTS = 2
    }
}
