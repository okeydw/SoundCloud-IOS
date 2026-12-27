package com.scd.android

object CatalogRepo {
    const val PAGE = 30
    private const val TTL_MS = 300_000L
    private const val MAX_ENTRIES = 48

    private class Cached<T>(val value: T, val atMs: Long)

    private val lock = Any()
    private val artistCache = LinkedHashMap<String, Cached<CatalogArtist>>()
    private val albumsCache = LinkedHashMap<String, Cached<List<ArtistAlbum>>>()
    private val tracksCache = LinkedHashMap<String, Cached<Pair<List<Track>, Boolean>>>()

    private fun <T> trim(map: LinkedHashMap<String, Cached<T>>) {
        while (map.size > MAX_ENTRIES) {
            val first = map.entries.iterator().next().key
            map.remove(first)
        }
    }

    fun cachedArtist(id: String, now: Long = nowMillis()): CatalogArtist? = locked(lock) {
        artistCache[id]?.takeIf { now - it.atMs < TTL_MS }?.value
    }

    fun putArtist(id: String, artist: CatalogArtist, now: Long = nowMillis()) = locked(lock) {
        artistCache.remove(id)
        artistCache[id] = Cached(artist, now)
        trim(artistCache)
    }

    fun cachedAlbums(id: String, now: Long = nowMillis()): List<ArtistAlbum>? = locked(lock) {
        albumsCache[id]?.takeIf { now - it.atMs < TTL_MS }?.value
    }

    fun putAlbums(id: String, albums: List<ArtistAlbum>, now: Long = nowMillis()) = locked(lock) {
        albumsCache.remove(id)
        albumsCache[id] = Cached(albums, now)
        trim(albumsCache)
    }

    fun clearCache() = locked(lock) {
        artistCache.clear()
        albumsCache.clear()
        tracksCache.clear()
    }

    suspend fun tracksPage(id: String, sort: String, page: Int, role: String = "any"): Pair<List<Track>, Boolean> {
        val key = "$id|$sort|$role"
        if (page == 0) {
            val now = nowMillis()
            locked(lock) { tracksCache[key]?.takeIf { now - it.atMs < TTL_MS }?.value }?.let { return it }
        }
        val res = Api.catalogArtistTracks(id, role, sort, page, PAGE)
        val real = res.collection.filter { !it.urn.startsWith("wanted:") }
        val result = real to res.collection.isNotEmpty()
        if (page == 0) locked(lock) {
            tracksCache.remove(key)
            tracksCache[key] = Cached(result, nowMillis())
            trim(tracksCache)
        }
        return result
    }

    fun scUserUrn(id: String) = soundCloudUserId(id)?.let { "soundcloud:users:$it" }

    fun findCatalogFor(userUrn: String, tracks: List<Track>): EnrichmentArtist? {
        val id = soundCloudUserId(userUrn) ?: return null
        return tracks.asSequence().flatMap { track ->
            sequenceOf(track.enrichment?.primary_artist) + track.enrichment?.participants.orEmpty().asSequence().map { it.artist }
        }.filterNotNull().firstOrNull { it.id.isNotBlank() && soundCloudUserId(it.sc_user_id) == id }
    }

    fun formatListen(ms: Long): Pair<Long, Long> {
        val minutes = ms / 60_000
        return (minutes / 60) to (minutes % 60)
    }
}
