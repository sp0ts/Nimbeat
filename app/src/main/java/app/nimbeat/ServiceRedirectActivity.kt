package app.nimbeat

import android.app.Activity
import android.content.Intent
import android.os.Bundle

/** La vuelta del navegador tras conectar Spotify o Tidal (nimbeat://spotify, nimbeat://tidal) para importar playlists. */
class ServiceRedirectActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        intent?.data?.toString()?.let((application as NimbeatApp).library.playlists::completeLogin)
        startActivity(Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP))
        finish()
    }
}
