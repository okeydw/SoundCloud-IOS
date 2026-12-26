package com.scd.android

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonPrimitive

@Serializable
data class PagedTracks(
    val collection: List<Track> = emptyList(),
    val page: Int = 0,
    val page_size: Int = 0,
    val has_more: Boolean = false,
    val sync: CollectionSync? = null,
) {
    val snapshotReady: Boolean get() = sync?.snapshotReady != false
    val complete: Boolean get() = !has_more && snapshotReady
}

data class ApkAsset(val name: String, val url: String, val size: Long)

data class ReleaseInfo(val tag: String, val url: String, val assets: List<ApkAsset>, val notes: String = "")

@Serializable
data class Track(
    val id: Long = 0,
    val urn: String,
    val title: String = "",
    val duration: Long = 0,
    val full_duration: Long? = null,
    val artwork_url: String? = null,
    val waveform_url: String? = null,
    val genre: String? = null,
    val permalink_url: String? = null,
    val user: TrackUser? = null,
    val access: String? = null,
    val policy: String? = null,
    val monetization_model: String? = null,
    @SerialName("_scd_meta") val scdMeta: ScdMeta? = null,
    val enrichment: TrackEnrichment? = null,
    val playback_count: Long? = null,
    val likes_count: Long? = null,
    val favoritings_count: Long? = null,
    val reposts_count: Long? = null,
    val comment_count: Long? = null,
    val release_date: String? = null,
    val created_at: String? = null,
    val publisher_metadata: TrackPublisher? = null,
    val videos: List<TrackVideo>? = null,
) {
    val catalogArtist: EnrichmentArtist? get() = enrichment?.primary_artist?.takeIf { it.id.isNotBlank() }

    val isPreview: Boolean get() = access == "preview"

    val goPlus: Boolean
        get() = access == "preview" ||
            policy == "SNIP" ||
            monetization_model == "SUB_HIGH_TIER"

    val unavailable: Boolean get() = access == "blocked"
}

@Serializable
data class TrackVideo(
    val kind: String = "",
    val url: String = "",
    val offsetMs: Long = 0,
    val loop: Boolean = false,
) {
    val available: Boolean get() = kind in VideoCovers.kinds && storageVideo.matches(url)

    fun sources(): List<String> {
        val match = storageVideo.matchEntire(url) ?: return emptyList()
        val service = match.groupValues[1]
        val path = "/video/" + match.groupValues[2]
        return (listOf(url) + Endpoints.serviceHosts(service).map { it + path }).distinct()
    }

    companion object {
        private val storageVideo = Regex("""https://(storage(?:-star)?)(?:\.r\d{1,2}\.relay)?\.scnative\.(?:dev|space)/video/([A-Za-z0-9_-][A-Za-z0-9._-]*)""")
    }
}

@Serializable
data class TrackPublisher(val artist: String? = null)

@Serializable
data class ScdMeta(
    val storage_state: String? = null,
    val storage_quality: String? = null,
)

@Serializable
data class TrackUser(
    val urn: String? = null,
    val username: String = "",
    val avatar_url: String? = null,
)

@Serializable
data class PagedUsers(
    val collection: List<Artist> = emptyList(),
    val page: Int = 0,
    val page_size: Int = 0,
    val has_more: Boolean = false,
)

@Serializable
data class Artist(
    val urn: String,
    val username: String = "",
    val avatar_url: String? = null,
    val followers_count: Int? = null,
    val track_count: Int? = null,
    val city: String? = null,
    val country_code: String? = null,
)

@Serializable
data class PagedPlaylists(
    val collection: List<Playlist> = emptyList(),
    val page: Int = 0,
    val page_size: Int = 0,
    val has_more: Boolean = false,
    val sync: CollectionSync? = null,
) {
    val snapshotReady: Boolean get() = sync?.snapshotReady != false
    val complete: Boolean get() = !has_more && snapshotReady
}

@Serializable
data class Playlist(
    val urn: String,
    val title: String = "",
    val artwork_url: String? = null,
    val track_count: Int = 0,
    val user: TrackUser? = null,
    val kind: String? = null,
    val sharing: String? = null,
    val last_modified: String? = null,
    val permalink_url: String? = null,
) {
    val isAlbum: Boolean
        get() = kind == "album" || kind == "ep" || kind == "single" || kind == "compilation"
}

data class CreatedPlaylist(val urn: String?, val queued: Boolean)

@Serializable
data class AuthStatus(
    val authenticated: Boolean = false,
    val username: String? = null,
)

@Serializable
data class LinkCreate(
    val linkRequestId: String = "",
    val claimToken: String = "",
    val expiresAt: String? = null,
)

@Serializable
data class LinkStatus(
    val status: String = "",
    val mode: String = "",
    val sessionId: String? = null,
    val error: String? = null,
)

@Serializable
data class LinkClaim(
    @SerialName("sessionId") val sessionId: String? = null,
    val mode: String = "",
)

@Serializable
data class MeProfile(
    val username: String = "",
    val avatar_url: String? = null,
    val urn: String? = null,
    val permalink_url: String? = null,
    val followers_count: Int? = null,
    val followings_count: Int? = null,
    val track_count: Int? = null,
)

@Serializable
data class Subscription(
    val premium: Boolean = false,
)

@Serializable
data class DownloadResponse(
    val track_urn: String = "",
    val candidates: List<DownloadCandidate> = emptyList(),
)

@Serializable
data class DownloadCandidate(
    val kind: String = "",
    val quality: String? = null,
    val preset: String? = null,
    val mime: String? = null,
    val url: String? = null,
    val manifest_url: String? = null,
    val content_type: String? = null,
    val init_base64: String? = null,
    val segments: List<String> = emptyList(),
    val key_base64: String? = null,
)

@Serializable
data class ResolveResult(
    val urn: String = "",
    val kind: String? = null,
    val title: String? = null,
) {
    val type: String
        get() = when {
            urn.startsWith("soundcloud:tracks:") -> "track"
            urn.startsWith("soundcloud:playlists:") || urn.startsWith("soundcloud:system-playlists:") -> "playlist"
            urn.startsWith("soundcloud:users:") -> "user"
            kind == "system-playlist" -> "playlist"
            else -> kind.orEmpty()
        }
}

@Serializable
data class LyricsResponse(
    val syncedLrc: String? = null,
    val plainText: String? = null,
    val source: String? = null,
    val language: String? = null,
    val status: String? = null,
    val syncedWords: String? = null,
    val own: Boolean = false,
    @OptIn(kotlinx.serialization.ExperimentalSerializationApi::class)
    @kotlinx.serialization.json.JsonNames("align_status", "alignStatus")
    val alignStatus: String? = null,
)

@Serializable
data class LyricsAlignResponse(
    val status: String = "",
)

@Serializable
data class DiscoverChartItem(
    val rank: Int = 0,
    val prev_rank: Int? = null,
    val unique_listeners: Int = 0,
    val capped_plays: Int = 0,
    val track: Track,
)

@Serializable
data class DiscoverChartResponse(
    val window: String = "7d",
    val computed_at: String? = null,
    val items: List<DiscoverChartItem> = emptyList(),
)

data class LyricLine(val timeMs: Long, val text: String, val words: List<LyricWord> = emptyList())

@Serializable
data class VibeSearchResponse(
    val items: List<Track> = emptyList(),
    val status: String? = null,
)

fun parseLrc(lrc: String): List<LyricLine> {
    val tag = Regex("^\\[(\\d{1,3}):(\\d{2})(?:[.:](\\d{1,3}))?]")
    val offset = Regex("(?im)^\\s*\\[offset:\\s*([+-]?\\d+)\\s*]").find(lrc)
        ?.groupValues?.get(1)?.toLongOrNull() ?: 0L
    return lrc.lineSequence().flatMap { raw ->
        var rest = raw.trim()
        val times = mutableListOf<Long>()
        while (true) {
            val match = tag.find(rest) ?: break
            val (minutes, seconds, fraction) = match.destructured
            times += (minutes.toLong() * 60_000 + seconds.toLong() * 1000 +
                fraction.padEnd(3, '0').toLong() - offset).coerceAtLeast(0)
            rest = rest.substring(match.value.length).trimStart()
        }
        times.map { timedLyricLine(it, rest.trim(), offset - (it - times.first())) }
    }.sortedBy { it.timeMs }.toList()
}

@Serializable
data class DislikeIds(
    val ids: List<String> = emptyList(),
)

@Serializable
data class WaveformJson(
    val width: Int = 0,
    val height: Int = 140,
    val samples: List<Int> = emptyList(),
)

@Serializable
data class LoginResponse(
    val url: String,
    val loginRequestId: String,
)

@Serializable
data class LoginStatus(
    val status: String,
    val step: String? = null,
    val sessionId: String? = null,
    val username: String? = null,
    val error: String? = null,
)

@Serializable
data class WavePayload(
    val tracks: List<WaveRec> = emptyList(),
    val cursor: String = "",
)

@Serializable
data class WaveRec(
    val id: JsonPrimitive,
    val score: Double? = null,
)

@Serializable
data class HistoryPage(
    val collection: List<HistoryEntry> = emptyList(),
    val total: Int = 0,
)

@Serializable
data class HistoryEntry(
    val id: String = "",
    val scTrackId: String,
    val title: String = "",
    val artistName: String = "",
    val artistUrn: String? = null,
    val artworkUrl: String? = null,
    val duration: Long = 0,
    val playedAt: String = "",
    val trackUrn: String? = null,
) {
    fun toTrack(): Track = Track(
        urn = trackUrn ?: if (scTrackId.isNotEmpty() && scTrackId.all { it.isDigit() }) "soundcloud:tracks:$scTrackId" else scTrackId,
        title = title,
        duration = duration,
        artwork_url = artworkUrl,
        user = TrackUser(urn = artistUrn, username = artistName),
    )
}
