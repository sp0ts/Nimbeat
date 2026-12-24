package android.webkit

/** Un error de página para las pruebas: el constructor de [WebResourceError] solo se ve desde su paquete. */
class FakeWebError(private val what: String) : WebResourceError() {
    override fun getErrorCode() = WebViewClient.ERROR_CONNECT
    override fun getDescription(): CharSequence = what
}
