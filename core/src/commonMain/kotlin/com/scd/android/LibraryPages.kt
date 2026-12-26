package com.scd.android

import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

internal object LibraryPages {
    enum class ListKind { LIKES, HISTORY }

    @Serializable
    data class Page(val tracks: List<Track>, val more: Boolean)

    var store: KvStore? = null
    private val lock = Any()

    fun clear() = locked(lock) { store?.edit()?.clear()?.apply(); CoreGateway.clearPages(); Unit }

    private val json = Json { ignoreUnknownKeys = true }

    private fun key(kind: ListKind, page: Int) = "library_${kind.name}_$page"

    suspend fun save(kind: ListKind, page: Int, tracks: List<Track>, more: Boolean, session: String?) = withContext(IoDispatcher) {
        if (session == null || session != Api.sessionId) return@withContext
        val payload = json.encodeToString(Page.serializer(), Page(tracks, more))
        locked(lock) {
            if (session == Api.sessionId) {
                store?.edit()?.putString(key(kind, page), payload)?.apply()
                CoreGateway.page("write", key(kind, page), session, payload)
            }
        }
        Unit
    }

    suspend fun read(kind: ListKind, page: Int): Page? = withContext(IoDispatcher) {
        val session = Api.sessionId ?: return@withContext null
        locked(lock) {
            if (session != Api.sessionId) return@locked null
            val name = key(kind, page)
            val legacy = store?.getString(name, null)
            val oldPage = legacy?.let { runCatching { json.decodeFromString(Page.serializer(), it) }.getOrNull() }
            val cached = CoreGateway.page("read", name, session)
            val cachedPage = cached?.let { runCatching { json.decodeFromString(Page.serializer(), it) }.getOrNull() }
            if (oldPage != null) {
                if (oldPage != cachedPage) CoreGateway.page("write", name, session, legacy)
                oldPage
            } else cachedPage
        }?.takeIf { session == Api.sessionId }
    }
}
