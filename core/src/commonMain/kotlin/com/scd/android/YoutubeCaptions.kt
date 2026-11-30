package com.scd.android

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json

internal object YoutubeCaptions {
    private val locks = List(8) { Mutex() }
    private val valid = Regex("[A-Za-z0-9_-]{11}")
    suspend fun load(id: String): LyricsResponse? = withContext(IoDispatcher) {
        if (!valid.matches(id)) return@withContext null
        locks[(id.hashCode() and Int.MAX_VALUE) % locks.size].withLock {
            val path = Dirs.sub("youtube-captions") + "/$id.json"
            val cached = runCatching { Fs.readText(path)?.let { Json.decodeFromString(LyricsResponse.serializer(), it) } }.getOrNull()
            if (cached?.hasText == true || Prefs.offline) return@withLock cached
            val found = fetchYoutubeCaptions(id) ?: return@withLock null
            val data = Json.encodeToString(LyricsResponse.serializer(), found)
            Fs.writeAtomic(path, data.encodeToByteArray())
            found
        }
    }

    fun afterDownload(id: String) {
        AppScope.scope.launch {
            try { load(id) }
            catch (e: CancellationException) { throw e }
            catch (e: Exception) { Logs.add("youtube", "captions: " + e::class.simpleName) }
        }
    }
}

internal expect suspend fun fetchYoutubeCaptions(id: String): LyricsResponse?
