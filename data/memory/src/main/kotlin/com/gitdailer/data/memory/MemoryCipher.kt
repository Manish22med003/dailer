package com.gitdailer.data.memory

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.inject.Inject
import javax.inject.Singleton

/** Encrypts Conversation Memory text and wraps per-file audio keys. */
interface MemoryCipher {
    fun encrypt(plain: String): String
    fun decrypt(cipherText: String): String?
    fun wrapKey(raw: ByteArray): String = encrypt(Base64.encodeToString(raw, Base64.NO_WRAP))
    fun unwrapKey(wrapped: String): ByteArray? = decrypt(wrapped)?.let { Base64.decode(it, Base64.NO_WRAP) }
    /** Destroys the master key: every transcript, summary and recording becomes unreadable at once. */
    fun destroy()
}

/**
 * AES-256-GCM with its own non-exportable Android Keystore key, separate from call notes, so
 * "delete all conversation memory" can crypto-shred everything by deleting one key, even data that
 * flash wear-levelling left behind.
 */
@Singleton
class KeystoreMemoryCipher @Inject constructor() : MemoryCipher {
    @Volatile private var cached: SecretKey? = null

    private fun key(): SecretKey = cached ?: synchronized(this) { cached ?: loadOrCreate().also { cached = it } }

    override fun encrypt(plain: String): String {
        val c = Cipher.getInstance(TRANSFORMATION)
        c.init(Cipher.ENCRYPT_MODE, key())
        return Base64.encodeToString(c.iv + c.doFinal(plain.toByteArray(Charsets.UTF_8)), Base64.NO_WRAP)
    }

    override fun decrypt(cipherText: String): String? = runCatching {
        val b = Base64.decode(cipherText, Base64.NO_WRAP)
        val c = Cipher.getInstance(TRANSFORMATION)
        c.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, b, 0, 12))
        String(c.doFinal(b, 12, b.size - 12), Charsets.UTF_8)
    }.getOrNull()

    override fun destroy() = synchronized(this) {
        runCatching { KeyStore.getInstance("AndroidKeyStore").apply { load(null) }.deleteEntry(ALIAS) }
        cached = null
    }

    private fun loadOrCreate(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getEntry(ALIAS, null) as? KeyStore.SecretKeyEntry)?.let { return it.secretKey }
        fun spec(strongBox: Boolean) = KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .apply { if (strongBox) setIsStrongBoxBacked(true) }
            .build()
        val gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        return runCatching { gen.init(spec(true)); gen.generateKey() }.getOrElse { gen.init(spec(false)); gen.generateKey() }
    }

    private companion object {
        const val ALIAS = "gitdailer.memory.v1"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
    }
}
