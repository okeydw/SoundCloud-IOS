package com.scd.android

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

@Serializable
data class PlaybackSnapshot(
    val sessionId: String = "",
    val tracks: List<Track> = emptyList(),
    val index: Int = 0,
    val urn: String = "",
    val positionMs: Long = 0L,
    val savedAt: Long = 0L,
)

object PlaybackResumption {
    private const val MAX_TRACKS = 200
    private val json = Json {
        ignoreUnknownKeys = true
        coerceInputValues = true
    }

    private fun filePath(): String = "${Dirs.files}/playback_resumption.json"

    fun save(tracks: List<Track>, index: Int, urn: String, positionMs: Long) {
        if (!Dirs.ready || tracks.isEmpty() || index !in tracks.indices) return
        val session = Api.sessionId.orEmpty()
        val start = (index - MAX_TRACKS / 2).coerceAtLeast(0)
        val end = (start + MAX_TRACKS).coerceAtMost(tracks.size)
        val sliced = tracks.subList(start, end)
        val adjustedIndex = (index - start).coerceIn(0, sliced.lastIndex)
        val snap = PlaybackSnapshot(
            sessionId = session,
            tracks = sliced,
            index = adjustedIndex,
            urn = urn,
            positionMs = positionMs.coerceAtLeast(0L),
            savedAt = nowMillis(),
        )
        runCatching {
            Fs.writeAtomic(filePath(), json.encodeToString(PlaybackSnapshot.serializer(), snap).encodeToByteArray())
        }
    }

    fun load(): PlaybackSnapshot? {
        if (!Dirs.ready) return null
        val bytes = Fs.readAtomic(filePath()) ?: return null
        val snap = runCatching {
            json.decodeFromString(PlaybackSnapshot.serializer(), bytes.decodeToString())
        }.getOrNull() ?: return null
        val session = Api.sessionId.orEmpty()
        if (snap.sessionId.isNotEmpty() && session.isNotEmpty() && snap.sessionId != session) return null
        if (snap.tracks.isEmpty() || snap.index !in snap.tracks.indices) return null
        return snap
    }

    fun clear() {
        if (!Dirs.ready) return
        runCatching { Fs.delete(filePath()) }
    }
}
