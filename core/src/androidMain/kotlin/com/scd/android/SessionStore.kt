package com.scd.android

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.nio.charset.StandardCharsets
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

interface SessionCipher {
    fun encrypt(plain: String): String
    fun decrypt(encoded: String): String
}

object AndroidKeystoreSessionCipher : SessionCipher {
    private const val ANDROID_KEYSTORE = "AndroidKeyStore"
    private const val KEY_ALIAS = "scd_session_aes_gcm_v1"
    private const val TRANSFORMATION = "AES/GCM/NoPadding"
    private const val GCM_TAG_BITS = 128
    private const val PREFIX = "v1:"
    private val lock = Any()

    private fun getOrCreateKey(): SecretKey = synchronized(lock) {
        val ks = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        (ks.getKey(KEY_ALIAS, null) as? SecretKey)?.let { return it }
        val gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        val spec = KeyGenParameterSpec.Builder(
            KEY_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .setRandomizedEncryptionRequired(true)
            .build()
        gen.init(spec)
        gen.generateKey()
    }

    override fun encrypt(plain: String): String {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey())
        val iv = cipher.iv
        val ciphertext = cipher.doFinal(plain.toByteArray(StandardCharsets.UTF_8))
        val ivB64 = Base64.encodeToString(iv, Base64.NO_WRAP)
        val dataB64 = Base64.encodeToString(ciphertext, Base64.NO_WRAP)
        return "$PREFIX$ivB64:$dataB64"
    }

    override fun decrypt(encoded: String): String {
        require(encoded.startsWith(PREFIX)) { "Unsupported session format" }
        val parts = encoded.removePrefix(PREFIX).split(':')
        require(parts.size == 2) { "Malformed encrypted session" }
        val iv = Base64.decode(parts[0], Base64.NO_WRAP)
        val ciphertext = Base64.decode(parts[1], Base64.NO_WRAP)
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, getOrCreateKey(), GCMParameterSpec(GCM_TAG_BITS, iv))
        val plain = cipher.doFinal(ciphertext)
        return String(plain, StandardCharsets.UTF_8)
    }
}

class KeystoreSessionKvStore(
    private val delegate: KvStore,
    private val cipher: SessionCipher = AndroidKeystoreSessionCipher,
) : KvStore by delegate {
    override fun getString(key: String, def: String?): String? {
        if (key != KEY_LEGACY) return delegate.getString(key, def)
        val encrypted = delegate.getString(KEY_ENCRYPTED, null)?.takeIf { it.isNotEmpty() }
        val legacy = delegate.getString(KEY_LEGACY, null)?.takeIf { it.isNotEmpty() }
        if (encrypted != null) {
            try {
                val decrypted = cipher.decrypt(encrypted)
                if (legacy != null) delegate.edit().remove(KEY_LEGACY).apply()
                return decrypted
            } catch (e: Exception) {
                logFailure("decrypt", e)
                if (legacy != null) {
                    val reEncrypted = runCatching { cipher.encrypt(legacy) }
                        .onFailure { logFailure("re-encrypt", it) }
                        .getOrNull()
                    val ed = delegate.edit()
                    if (reEncrypted != null) {
                        ed.putString(KEY_ENCRYPTED, reEncrypted)
                        ed.remove(KEY_LEGACY)
                    } else {
                        ed.remove(KEY_ENCRYPTED)
                    }
                    ed.apply()
                    return legacy
                }
                delegate.edit().remove(KEY_ENCRYPTED).apply()
                return def
            }
        }
        if (legacy != null) {
            val migrated = runCatching { cipher.encrypt(legacy) }
                .onFailure { logFailure("migrate", it) }
                .getOrNull()
            if (migrated != null) {
                delegate.edit().putString(KEY_ENCRYPTED, migrated).remove(KEY_LEGACY).apply()
            }
            return legacy
        }
        return def
    }

    override fun contains(key: String): Boolean {
        if (key != KEY_LEGACY) return delegate.contains(key)
        return delegate.contains(KEY_ENCRYPTED) || delegate.contains(KEY_LEGACY)
    }

    override fun edit(): KvEditor = Editor(delegate.edit(), cipher)

    private class Editor(
        private val inner: KvEditor,
        private val cipher: SessionCipher,
    ) : KvEditor by inner {
        override fun putString(key: String, value: String?): KvEditor = apply {
            if (key != KEY_LEGACY) {
                inner.putString(key, value)
                return@apply
            }
            if (value.isNullOrEmpty()) {
                inner.remove(KEY_ENCRYPTED)
                inner.remove(KEY_LEGACY)
                return@apply
            }
            val encrypted = runCatching { cipher.encrypt(value) }
                .onFailure { logFailure("encrypt", it) }
                .getOrNull()
            if (encrypted != null) {
                inner.putString(KEY_ENCRYPTED, encrypted)
                inner.remove(KEY_LEGACY)
            } else {
                inner.putString(KEY_LEGACY, value)
                inner.remove(KEY_ENCRYPTED)
            }
        }

        override fun remove(key: String): KvEditor = apply {
            inner.remove(key)
            if (key == KEY_LEGACY) inner.remove(KEY_ENCRYPTED)
        }
    }

    companion object {
        const val KEY_LEGACY = "session_id"
        const val KEY_ENCRYPTED = "session_id_enc"

        private fun logFailure(action: String, error: Throwable) {
            runCatching { Logs.add("session", "keystore $action failed: ${error.javaClass.simpleName}") }
        }
    }
}
