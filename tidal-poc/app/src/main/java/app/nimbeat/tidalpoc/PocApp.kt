package app.nimbeat.tidalpoc

import android.app.Application

class PocApp : Application() {
    lateinit var store: SessionStore
        private set
    lateinit var tidal: TidalClient
        private set
    lateinit var player: PlayerController
        private set

    override fun onCreate() {
        super.onCreate()
        store = SessionStore(this)
        tidal = TidalClient(store)
        player = PlayerController(this)
    }
}
