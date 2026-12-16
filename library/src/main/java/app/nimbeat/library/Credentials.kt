package app.nimbeat.library

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** Dónde se guardan los tokens de las cuentas (D-84). */
interface Credentials {
    fun get(name: String): String?
    fun put(name: String, value: String)
    fun remove(name: String)
}

/**
 * Tokens cifrados con AES-GCM y una clave del Android Keystore, que no sale del teléfono. Si la clave se pierde
 * (por ejemplo, al restaurar el teléfono), el valor no se puede leer y la cuenta pide conectarse otra vez.
 */
class KeystoreCredentials(context: Context) : Credentials {
    private val prefs = context.getSharedPreferences("credentials", Context.MODE_PRIVATE)

    private fun key(): SecretKey = synchronized(this) {
        val ks = KeyStore.getInstance(PROVIDER).apply { load(null) }
        (ks.getEntry(ALIAS, null) as? KeyStore.SecretKeyEntry)?.secretKey ?: KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, PROVIDER).run {
            init(KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build())
            generateKey()
        }
    }

    override fun get(name: String): String? {
        val stored = prefs.getString(name, null) ?: return null
        return runCatching {
            val (iv, data) = stored.split(':').map { Base64.decode(it, Base64.NO_WRAP) }
            val c = Cipher.getInstance(TRANSFORMATION)
            c.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, iv))
            String(c.doFinal(data), Charsets.UTF_8)
        }.getOrNull()
    }

    override fun put(name: String, value: String) {
        val c = Cipher.getInstance(TRANSFORMATION)
        c.init(Cipher.ENCRYPT_MODE, key())
        val data = c.doFinal(value.toByteArray(Charsets.UTF_8))
        prefs.edit().putString(name, Base64.encodeToString(c.iv, Base64.NO_WRAP) + ":" + Base64.encodeToString(data, Base64.NO_WRAP)).apply()
    }

    override fun remove(name: String) { prefs.edit().remove(name).apply() }

    private companion object {
        const val PROVIDER = "AndroidKeyStore"
        const val ALIAS = "nimbeat.credentials"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
    }
}

/** Para las pruebas: en memoria. */
class MemoryCredentials : Credentials {
    private val map = HashMap<String, String>()
    override fun get(name: String) = synchronized(map) { map[name] }
    override fun put(name: String, value: String) { synchronized(map) { map[name] = value } }
    override fun remove(name: String) { synchronized(map) { map.remove(name) } }
}
