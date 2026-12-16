package app.nimbeat

import android.app.Activity
import android.content.Intent
import android.os.Bundle

/** Recibe la vuelta del navegador tras el login de Dropbox (db-<app key>://oauth2), la entrega a la biblioteca y vuelve a Nimbeat. */
class DropboxRedirectActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val library = (application as NimbeatApp).library
        intent?.data?.takeIf(library.dropbox::isRedirect)?.let(library::completeDropboxLogin)
        startActivity(Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP))
        finish()
    }
}
