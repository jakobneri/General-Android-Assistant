package com.n3ri.assistant.tools

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.security.GeneralSecurityException
import java.security.KeyStore
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** Encrypts secrets with a key that cannot leave the secure hardware of the phone. */
object Vault {
    private const val STORE = "AndroidKeyStore"
    private const val KEY = "vault"
    private const val METHOD = "AES/GCM/NoPadding"
    private const val IV_SIZE = 12

    fun lock(secret: ByteArray): String {
        val cipher = Cipher.getInstance(METHOD).apply { init(Cipher.ENCRYPT_MODE, key() ?: newKey()) }
        return Base64.getEncoder().encodeToString(cipher.iv + cipher.doFinal(secret))
    }

    /** The secret, or null if the text or the key is damaged or missing. */
    fun open(text: String): ByteArray? = try {
        val bytes = Base64.getDecoder().decode(text)
        Cipher.getInstance(METHOD).run {
            init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, bytes, 0, IV_SIZE))
            doFinal(bytes, IV_SIZE, bytes.size - IV_SIZE)
        }
    } catch (_: GeneralSecurityException) {
        null
    } catch (_: IllegalArgumentException) {
        null
    }

    private fun key() = KeyStore.getInstance(STORE).apply { load(null) }.getKey(KEY, null) as SecretKey?

    private fun newKey(): SecretKey = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, STORE).run {
        init(
            KeyGenParameterSpec.Builder(KEY, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .build(),
        )
        generateKey()
    }
}
