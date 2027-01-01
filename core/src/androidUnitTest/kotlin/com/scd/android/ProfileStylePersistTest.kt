package com.scd.android

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class ProfileStylePersistTest {
    private class MemKvStore : KvStore {
        private val data = mutableMapOf<String, Any?>()
        override fun getString(key: String, def: String?): String? = data[key] as? String ?: def
        override fun getBoolean(key: String, def: Boolean): Boolean = data[key] as? Boolean ?: def
        override fun getInt(key: String, def: Int): Int = data[key] as? Int ?: def
        override fun getLong(key: String, def: Long): Long = data[key] as? Long ?: def
        override fun getFloat(key: String, def: Float): Float = data[key] as? Float ?: def
        @Suppress("UNCHECKED_CAST")
        override fun getStringSet(key: String, def: Set<String>?): Set<String>? = data[key] as? Set<String> ?: def
        override fun contains(key: String): Boolean = key in data
        override fun all(): Map<String, Any?> = data.toMap()
        override fun edit(): KvEditor = object : KvEditor {
            private val pending = mutableMapOf<String, Any?>()
            private val removed = mutableSetOf<String>()
            private var cleared = false
            override fun putString(key: String, value: String?): KvEditor = apply { pending[key] = value; removed.remove(key) }
            override fun putBoolean(key: String, value: Boolean): KvEditor = apply { pending[key] = value; removed.remove(key) }
            override fun putInt(key: String, value: Int): KvEditor = apply { pending[key] = value; removed.remove(key) }
            override fun putLong(key: String, value: Long): KvEditor = apply { pending[key] = value; removed.remove(key) }
            override fun putFloat(key: String, value: Float): KvEditor = apply { pending[key] = value; removed.remove(key) }
            override fun putStringSet(key: String, value: Set<String>?): KvEditor = apply { pending[key] = value; removed.remove(key) }
            override fun remove(key: String): KvEditor = apply { removed += key; pending.remove(key) }
            override fun clear(): KvEditor = apply { cleared = true; pending.clear(); removed.clear() }
            override fun apply() {
                if (cleared) data.clear()
                removed.forEach(data::remove)
                data.putAll(pending)
            }
        }
    }

    @Test
    fun nickStyleAndUserTagPersistAcrossReinit() {
        val kv = MemKvStore()
        val styleJson = """{"user_urn":"soundcloud:users:7","font_kind":"preset","font_id":"syne","gradient_colors":["#ff00aa","#00ffff"],"gradient_angle":120,"gradient_speed":4,"glow_intensity":1}"""
        val tagJson = """{"user_urn":"soundcloud:users:7","custom_label":"OG","style":"prism","active_tag_id":"t1"}"""
        kv.edit().putString("nick_style_mine", styleJson).putString("user_tag_mine", tagJson).putString("user_tag_active_id", "t1").apply()

        NickStyles.init(kv)
        UserTags.init(kv)

        assertEquals("preset", NickStyles.mine?.font_kind)
        assertEquals("syne", NickStyles.mine?.font_id)
        assertEquals("OG", UserTags.mine?.custom_label)
        assertEquals("t1", UserTags.myActiveTagId)

        NickStyles.reset()
        UserTags.reset()
        assertNull(NickStyles.mine)
        assertNull(UserTags.mine)
        assertNull(kv.getString("nick_style_mine", null))
        assertNull(kv.getString("user_tag_mine", null))
    }
}
