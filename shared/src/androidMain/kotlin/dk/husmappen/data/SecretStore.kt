package dk.husmappen.data

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.io.File
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Gemmer mailens adgangskode krypteret med en nøgle, der ligger i telefonens Keystore.
 * Adgangskoden står aldrig i data.json og kommer aldrig med i sikkerhedskopien.
 */
object SecretStore {
    private const val ALIAS = "husmappen-mail"
    private const val FILE = "mailpw.bin"

    private fun key(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getKey(ALIAS, null) as? SecretKey)?.let { return it }
        val gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        gen.init(
            KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build(),
        )
        return gen.generateKey()
    }

    fun has(context: Context): Boolean = File(context.filesDir, FILE).exists()

    fun save(context: Context, secret: String) {
        if (secret.isEmpty()) {
            clear(context)
            return
        }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key())
        val enc = cipher.doFinal(secret.toByteArray(Charsets.UTF_8))
        val iv = cipher.iv
        File(context.filesDir, FILE).writeBytes(byteArrayOf(iv.size.toByte()) + iv + enc)
    }

    fun load(context: Context): String? {
        val f = File(context.filesDir, FILE)
        if (!f.exists()) return null
        return try {
            val b = f.readBytes()
            val n = b[0].toInt()
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, b.copyOfRange(1, 1 + n)))
            String(cipher.doFinal(b.copyOfRange(1 + n, b.size)), Charsets.UTF_8)
        } catch (e: Exception) {
            null
        }
    }

    fun clear(context: Context) {
        File(context.filesDir, FILE).delete()
    }
}
