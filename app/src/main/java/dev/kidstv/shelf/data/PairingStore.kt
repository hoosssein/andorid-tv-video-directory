package dev.kidstv.shelf.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.security.SecureRandom

/**
 * Secrets that let a phone edit the list.
 * - [token]: long secret inside the QR code link.
 * - [code]: 6 digits shown on the TV, for typing the address by hand.
 */
class PairingStore(context: Context) {

    data class Secrets(val token: String, val code: String)

    private val prefs = context.getSharedPreferences("pairing", Context.MODE_PRIVATE)
    private val random = SecureRandom()
    private val _secrets = MutableStateFlow(load())

    val secrets: StateFlow<Secrets> = _secrets.asStateFlow()

    private fun load(): Secrets {
        val token = prefs.getString(KEY_TOKEN, null)
        val code = prefs.getString(KEY_CODE, null)
        return if (token != null && code != null) Secrets(token, code) else generate()
    }

    /** Makes new secrets. Phones that were paired before must scan the QR code again. */
    fun regenerate(): Secrets = generate().also { _secrets.value = it }

    private fun generate(): Secrets {
        val token = buildString { repeat(32) { append(ALPHABET[random.nextInt(ALPHABET.length)]) } }
        val code = (0 until 6).joinToString("") { random.nextInt(10).toString() }
        prefs.edit().putString(KEY_TOKEN, token).putString(KEY_CODE, code).apply()
        return Secrets(token, code)
    }

    private companion object {
        const val KEY_TOKEN = "token"
        const val KEY_CODE = "code"
        const val ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZabcdefghijkmnopqrstuvwxyz23456789"
    }
}
