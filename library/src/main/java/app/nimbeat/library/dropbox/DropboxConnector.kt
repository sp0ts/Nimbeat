package app.nimbeat.library.dropbox

import app.nimbeat.library.tr

import android.content.Context
import android.net.Uri
import app.nimbeat.library.Credentials
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import okhttp3.OkHttpClient

/**
 * Cuentas de Dropbox (D-44, D-48, D-84): el login con PKCE en el navegador, un cliente por cuenta y su refresh token
 * cifrado. Varias fuentes de la misma cuenta comparten el token.
 */
class DropboxConnector(context: Context, appKey: String, private val credentials: Credentials, private val http: OkHttpClient) {
    val auth = DropboxAuth(appKey, http)
    // Lo que hace falta para terminar el login si Android cierra la app mientras el navegador está abierto.
    private val pending = context.getSharedPreferences("dropbox_login", Context.MODE_PRIVATE)
    private val clients = HashMap<String, DropboxClient>()

    sealed interface State {
        data object Idle : State
        data object Waiting : State
        data object Working : State
        data class Choose(val account: DropboxAccount) : State
        data class Failed(val message: String) : State
    }

    private val _state = MutableStateFlow<State>(State.Idle)
    val state: StateFlow<State> = _state

    /** La dirección para abrir en el navegador. [chooseAccount] fuerza elegir cuenta (para conectar otra). */
    fun begin(chooseAccount: Boolean): String {
        val verifier = DropboxAuth.newVerifier()
        val st = DropboxAuth.newState()
        pending.edit().putString("verifier", verifier).putString("state", st).apply()
        _state.value = State.Waiting
        return auth.authorizeUrl(verifier, st, chooseAccount)
    }

    fun isRedirect(uri: Uri) = uri.scheme == auth.redirectScheme && uri.host == DropboxAuth.REDIRECT_HOST

    /** Vuelta del navegador: cambia el código por los tokens, guarda el refresh token y pasa a elegir la carpeta. */
    suspend fun complete(uri: Uri) {
        val verifier = pending.getString("verifier", null)
        val expected = pending.getString("state", null)
        pending.edit().clear().apply()
        val code = uri.getQueryParameter("code")
        when {
            uri.getQueryParameter("error") != null -> { _state.value = State.Failed(tr("Se canceló el acceso a Dropbox", "Dropbox access was cancelled")); return }
            verifier == null || code == null || uri.getQueryParameter("state") != expected -> {
                _state.value = State.Failed(tr("El login de Dropbox no coincide con el que se pidió: vuelve a intentarlo", "The Dropbox sign-in doesn't match the one requested: try again")); return
            }
        }
        _state.value = State.Working
        try {
            val token = auth.exchangeCode(code!!, verifier!!)
            val refresh = token.refreshToken ?: throw DropboxAuthException(tr("Dropbox no devolvió el refresh token", "Dropbox didn't return the refresh token"))
            credentials.put(key(token.accountId), refresh)
            val client = client(token.accountId)
            client.prime(token)
            val account = client.currentAccount()
            _state.value = State.Choose(account.copy(accountId = account.accountId.ifBlank { token.accountId }))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            _state.value = State.Failed(tr("No se pudo conectar Dropbox: ${e.message ?: e.javaClass.simpleName}", "Couldn't connect Dropbox: ${e.message ?: e.javaClass.simpleName}"))
        }
    }

    fun reset() { _state.value = State.Idle }

    fun client(accountId: String): DropboxClient = synchronized(clients) {
        clients.getOrPut(accountId) {
            DropboxClient(auth, { credentials.get(key(accountId)) ?: throw DropboxAuthException("No hay sesión guardada") }, http)
        }
    }

    fun hasLogin(accountId: String) = credentials.get(key(accountId)) != null

    /** Olvida la cuenta: borra el token del teléfono (en Dropbox, el permiso se quita desde su web). */
    fun forget(accountId: String) {
        credentials.remove(key(accountId))
        synchronized(clients) { clients.remove(accountId) }
    }

    private fun key(accountId: String) = "dropbox:$accountId"
}
