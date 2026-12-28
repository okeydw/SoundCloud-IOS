package com.scd.android

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.security.GeneralSecurityException

class SessionStoreTest {
    private class MemoryKvStore(initial: Map<String, Any?> = emptyMap()) : KvStore {
        val data = HashMap(initial)

        override fun getString(key: String, def: String?): String? = data[key] as? String ?: def
        override fun getBoolean(key: String, def: Boolean): Boolean = data[key] as? Boolean ?: def
        override fun getInt(key: String, def: Int): Int = data[key] as? Int ?: def
        override fun getLong(key: String, def: Long): Long = data[key] as? Long ?: def
        override fun getFloat(key: String, def: Float): Float = data[key] as? Float ?: def
        @Suppress("UNCHECKED_CAST")
        override fun getStringSet(key: String, def: Set<String>?): Set<String>? = data[key] as? Set<String> ?: def
        override fun contains(key: String): Boolean = data.containsKey(key)
        override fun all(): Map<String, Any?> = HashMap(data)

        override fun edit(): KvEditor = object : KvEditor {
            private val ops = ArrayList<() -> Unit>()
            override fun putString(key: String, value: String?): KvEditor = apply { ops += { if (value == null) data.remove(key) else data[key] = value } }
            override fun putBoolean(key: String, value: Boolean): KvEditor = apply { ops += { data[key] = value } }
            override fun putInt(key: String, value: Int): KvEditor = apply { ops += { data[key] = value } }
            override fun putLong(key: String, value: Long): KvEditor = apply { ops += { data[key] = value } }
            override fun putFloat(key: String, value: Float): KvEditor = apply { ops += { data[key] = value } }
            override fun putStringSet(key: String, value: Set<String>?): KvEditor = apply { ops += { if (value == null) data.remove(key) else data[key] = value } }
            override fun remove(key: String): KvEditor = apply { ops += { data.remove(key) } }
            override fun clear(): KvEditor = apply { ops += { data.clear() } }
            override fun apply() { ops.forEach { it() } }
        }
    }

    private class FakeCipher(
        var failEncrypt: Boolean = false,
        var failDecrypt: Boolean = false,
    ) : SessionCipher {
        override fun encrypt(plain: String): String {
            if (failEncrypt) throw GeneralSecurityException("encrypt error")
            return "enc:" + plain.reversed()
        }

        override fun decrypt(encoded: String): String {
            if (failDecrypt) throw GeneralSecurityException("decrypt error")
            require(encoded.startsWith("enc:"))
            return encoded.removePrefix("enc:").reversed()
        }
    }

    @Test
    fun roundTripStoresEncryptedAndClearsLegacy() {
        val raw = MemoryKvStore(mapOf(KeystoreSessionKvStore.KEY_LEGACY to "old"))
        val store = KeystoreSessionKvStore(raw, FakeCipher())

        store.edit().putString(KeystoreSessionKvStore.KEY_LEGACY, "tok-123").apply()

        assertNull(raw.data[KeystoreSessionKvStore.KEY_LEGACY])
        assertTrue((raw.data[KeystoreSessionKvStore.KEY_ENCRYPTED] as? String)?.startsWith("enc:") == true)
        assertEquals("tok-123", store.getString(KeystoreSessionKvStore.KEY_LEGACY, null))
    }

    @Test
    fun migratesLegacyPlaintextOnFirstLoad() {
        val raw = MemoryKvStore(mapOf(KeystoreSessionKvStore.KEY_LEGACY to "legacy-token"))
        val store = KeystoreSessionKvStore(raw, FakeCipher())

        val loaded = store.getString(KeystoreSessionKvStore.KEY_LEGACY, null)

        assertEquals("legacy-token", loaded)
        assertNull(raw.data[KeystoreSessionKvStore.KEY_LEGACY])
        assertEquals("enc:" + "legacy-token".reversed(), raw.data[KeystoreSessionKvStore.KEY_ENCRYPTED])
    }

    @Test
    fun logoutRemovesBothKeys() {
        val raw = MemoryKvStore(
            mapOf(
                KeystoreSessionKvStore.KEY_LEGACY to "old",
                KeystoreSessionKvStore.KEY_ENCRYPTED to "enc:dlo",
            ),
        )
        val store = KeystoreSessionKvStore(raw, FakeCipher())

        store.edit().putString(KeystoreSessionKvStore.KEY_LEGACY, null).apply()

        assertTrue(raw.data.isEmpty())
    }

    @Test
    fun corruptCiphertextClearsEncryptedKeyAndReturnsNull() {
        val raw = MemoryKvStore(mapOf(KeystoreSessionKvStore.KEY_ENCRYPTED to "enc:broken"))
        val store = KeystoreSessionKvStore(raw, FakeCipher(failDecrypt = true))

        val loaded = store.getString(KeystoreSessionKvStore.KEY_LEGACY, null)

        assertNull(loaded)
        assertNull(raw.data[KeystoreSessionKvStore.KEY_ENCRYPTED])
    }

    @Test
    fun encryptFailureFallsBackToLegacyWithoutLosingSession() {
        val raw = MemoryKvStore()
        val store = KeystoreSessionKvStore(raw, FakeCipher(failEncrypt = true))

        store.edit().putString(KeystoreSessionKvStore.KEY_LEGACY, "fallback-tok").apply()

        assertEquals("fallback-tok", raw.data[KeystoreSessionKvStore.KEY_LEGACY])
        assertNull(raw.data[KeystoreSessionKvStore.KEY_ENCRYPTED])
        assertEquals("fallback-tok", store.getString(KeystoreSessionKvStore.KEY_LEGACY, null))
    }

    @Test
    fun otherKeysPassThroughUnencrypted() {
        val raw = MemoryKvStore()
        val store = KeystoreSessionKvStore(raw, FakeCipher())

        store.edit().putString("username", "alice").apply()

        assertEquals("alice", raw.data["username"])
        assertEquals("alice", store.getString("username", null))
    }
}
