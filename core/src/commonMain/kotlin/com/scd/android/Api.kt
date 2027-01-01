package com.scd.android

import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.io.IOException
import kotlinx.serialization.DeserializationStrategy
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.nullable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import kotlin.concurrent.Volatile
import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi

const val LOCAL_RADIO_CURSOR = "local-radio"

interface WaveBackup {
    suspend fun batch(limit: Int): List<Track>
    fun reset()
    fun likeSeed(): String?
}

object Api {
    val API_BASE get() = if (Endpoints.starApiActive) Endpoints.API_STAR else Endpoints.apiBase
    val CONTROL_BASE get() = Endpoints.serviceHosts("api").first()
    val STREAM_BASE get() = Endpoints.streamBase
    val IMAGES_BASE get() = Endpoints.imageBase

    private const val KEY_SESSION = "session_id"

    private var store: KvStore? = null

    var waveBackup: WaveBackup? = null

    var onSessionCleared: () -> Unit = {}

    @Volatile
    var sessionId: String? = null
        private set

    fun attachStore(kv: KvStore) {
        if (store == null) store = kv
    }

    fun loadSession() {
        sessionId = store?.getString(KEY_SESSION, null)
    }

    fun storeSession(id: String?) {
        val switched = sessionId != id
        sessionId = id
        if (switched) Likes.reset()
        store?.edit()?.putString(KEY_SESSION, id)?.apply()
        if (id == null) onSessionCleared()
    }

    private val json = Json {
        ignoreUnknownKeys = true
        coerceInputValues = true
    }

    fun neverReachedServer(e: Throwable): Boolean = isUnreachable(e)

    private fun sessionHeader(): List<Pair<String, String>> = sessionId?.let { listOf("x-session-id" to it) }.orEmpty()

    private suspend fun mutate(method: String, path: String, body: HttpBody?, session: String? = sessionId): String =
        withContext(IoDispatcher) {
            val bases = Endpoints.hostsFor(path)
            var last: Exception? = null
            for ((i, base) in bases.withIndex()) {
                if (session != sessionId) throw kotlinx.coroutines.CancellationException("Session changed")
                val hasNext = i < bases.lastIndex
                val host = base.removePrefix("https://")
                val req = HttpRequest(base + path, method, session?.let { listOf("x-session-id" to it) }.orEmpty(), body, HttpProfile.MUTATE)
                try {
                    Http.execute(req).let { res ->
                        val text = res.text()
                        if (res.isSuccessful) return@withContext text
                        Logs.add("api", "$method $path → ${res.code} @$host ${text.take(120).replace('\n', ' ')}")
                        val starGate = Endpoints.isStarApi(base) && res.code == 403
                        if (hasNext && starGate) {
                            last = ApiHttpException(res.code, text.take(300))
                            return@let
                        }
                        if (res.code == 401) SessionState.markExpired()
                        throw ApiHttpException(res.code, text.take(300))
                    }
                } catch (e: ApiHttpException) {
                    throw e
                } catch (e: IOException) {
                    Logs.add("api", "$method $path fail ${e::class.simpleName} @$host")
                    last = e
                    if (!hasNext || !neverReachedServer(e)) throw e
                }
            }
            throw last ?: IOException("mutation failed")
        }

    suspend fun vibeSearch(q: String, limit: Int = 48): VibeSearchResponse =
        getJson("$API_BASE/search/vibe?q=${enc(q)}&limit=$limit", VibeSearchResponse.serializer())

    suspend fun searchTracks(q: String, page: Int = 0, limit: Int = 20): PagedTracks =
        getJson("$API_BASE/tracks?limit=$limit&page=$page&q=${enc(q)}", PagedTracks.serializer())

    suspend fun searchPlaylists(q: String, page: Int = 0, limit: Int = 20): PagedPlaylists =
        getJson("$API_BASE/playlists?limit=$limit&page=$page&q=${enc(q)}", PagedPlaylists.serializer())

    suspend fun searchUsers(q: String, page: Int = 0, limit: Int = 20): PagedUsers =
        getJson("$API_BASE/users?limit=$limit&page=$page&q=${enc(q)}", PagedUsers.serializer())

    suspend fun user(urn: String): Artist =
        getReadyJson("$API_BASE/users/${enc(urn)}", Artist.serializer())

    suspend fun userTracks(urn: String, page: Int = 0, limit: Int = 30): PagedTracks =
        getReadyJson("$API_BASE/users/${enc(urn)}/tracks?limit=$limit&page=$page", PagedTracks.serializer())

    suspend fun userPlaylists(urn: String, page: Int = 0, limit: Int = 30): PagedPlaylists =
        getReadyJson("$API_BASE/users/${enc(urn)}/playlists?limit=$limit&page=$page", PagedPlaylists.serializer())

    suspend fun authLogin(): LoginResponse =
        getJson("$API_BASE/auth/login", LoginResponse.serializer())

    suspend fun authLoginStatus(id: String): LoginStatus =
        getJson("$API_BASE/auth/login/status?id=${enc(id)}", LoginStatus.serializer(), fresh = true)

    suspend fun playlistInfo(urn: String): Playlist =
        getJson("$API_BASE/playlists/${enc(urn)}", Playlist.serializer())

    suspend fun trackByUrn(urn: String): Track =
        getJson("$API_BASE/tracks/${enc(urn)}", Track.serializer()).also {
            DurationCache.record(it.urn, maxOf(it.duration, it.full_duration ?: 0L))
        }

    @Volatile
    var lastResolvedTrack: Track? = null
        private set

    private suspend fun expandShortLink(url: String): String {
        val host = url.substringAfter("://").substringBefore('/').lowercase()
        if (host != "on.soundcloud.com") return url
        return runCatching {
            Http.execute(
                HttpRequest(url, headers = listOf("User-Agent" to "Mozilla/5.0"), profile = HttpProfile.SHORT_LINK, discardBody = true),
            ).finalUrl
        }.getOrDefault(url).also { Logs.add("link", "short → ${it.substringAfter("://").substringBefore('?')}") }
    }

    private val profileTabs = setOf(
        "tracks", "albums", "sets", "reposts", "likes", "popular-tracks", "followers", "following",
        "comments", "spotlight", "playlists", "toptracks",
    )

    fun normalizeLink(url: String): String {
        val scheme = url.substringBefore("://", "https")
        val rest = url.substringAfter("://")
        val host = rest.substringBefore('/').lowercase().removePrefix("www.").removePrefix("m.")
        val query = rest.substringAfter('?', "").let { if (it.isEmpty()) "" else "?$it" }
        val segs = rest.substringAfter('/', "").substringBefore('?').split('/').filter { it.isNotEmpty() }
        val path = if (segs.size == 2 && segs[1].lowercase() in profileTabs) listOf(segs[0]) else segs
        return "$scheme://$host/" + path.joinToString("/") + query
    }

    private fun looksLikeTrack(url: String): Boolean {
        val segs = url.substringAfter("://").substringAfter('/', "").substringBefore('?')
            .split('/').filter { it.isNotEmpty() }
        return segs.size == 2 && segs[1].lowercase() !in profileTabs
    }

    private suspend fun resolveOnStream(clean: String): ResolveResult? {
        val bases = Endpoints.serviceHosts("stream-star") + Endpoints.serviceHosts("stream")
        for (base in bases.distinct()) {
            val body = runCatching {
                val res = Http.execute(HttpRequest("$base/resolve?url=${enc(clean)}", profile = HttpProfile.PROBE, forceNetwork = true))
                if (res.isSuccessful) res.text() else {
                    Logs.add("link", "resolve HTTP ${res.code} @${base.removePrefix("https://")}")
                    null
                }
            }.getOrNull() ?: continue
            val parsed = runCatching { json.decodeFromString(ResolveResult.serializer(), body) }.getOrNull()
                ?.takeIf { it.urn.isNotEmpty() } ?: continue
            if (parsed.type == "track") {
                lastResolvedTrack = runCatching { json.decodeFromString(Track.serializer(), body) }.getOrNull()
            }
            Logs.add("link", "resolved ${parsed.type} via ${base.removePrefix("https://")}")
            return parsed
        }
        return null
    }

    suspend fun resolve(url: String): ResolveResult? = withContext(IoDispatcher) {
        val expanded = expandShortLink(Links.withScheme(url))
        val target = if (expanded.substringAfter("://").substringBefore('/').equals("w.soundcloud.com", true)) {
            val inner = Links.widgetTarget(expanded) ?: return@withContext null
            Links.widgetResource(inner)?.let { return@withContext it }
            expandShortLink(inner)
        } else expanded
        val clean = normalizeLink(shareUrl(target))
        val track = looksLikeTrack(clean)
        if (track) resolveOnStream(clean)?.let { return@withContext it }
        val viaApi = runCatching { getJson("$API_BASE/resolve?url=${enc(clean)}", ResolveResult.serializer()) }
            .onFailure { Logs.add("link", "resolve failed: ${it.message?.take(120)}") }
            .getOrNull()
            ?.takeIf { it.urn.isNotEmpty() }
        if (viaApi != null) {
            Logs.add("link", "resolved ${viaApi.type} via api")
            return@withContext viaApi
        }
        if (!track) resolveOnStream(clean) else null
    }

    fun shareUrl(url: String): String {
        val trimmed = url.trim().substringBefore('#')
        val q = trimmed.indexOf('?')
        if (q < 0) return trimmed
        val base = trimmed.substring(0, q)
        val kept = trimmed.substring(q + 1)
            .split('&')
            .filter { part ->
                part.isNotEmpty() &&
                    !part.startsWith("utm_") &&
                    !part.startsWith("si=") &&
                    !part.startsWith("ref=") &&
                    !part.startsWith("in=")
            }
        return if (kept.isEmpty()) base else base + "?" + kept.joinToString("&")
    }

    suspend fun relatedTracks(urn: String, limit: Int = 40, page: Int = 0): PagedTracks =
        getJson("$API_BASE/tracks/${enc(urn)}/related?limit=$limit&page=$page", PagedTracks.serializer())

    suspend fun tracksByIds(ids: List<String>): List<Track>? {
        if (ids.isEmpty()) return emptyList()
        val out = LinkedHashMap<String, Track>()
        for (chunk in ids.distinct().chunked(50)) {
            val body = runCatching {
                getJson("$API_BASE/tracks?ids=${chunk.joinToString(",") { enc(it.removePrefix("soundcloud:tracks:")) }}&limit=${chunk.size}&page=0", kotlinx.serialization.json.JsonElement.serializer(), fresh = true)
            }.getOrNull() ?: return null
            val list = when (body) {
                is kotlinx.serialization.json.JsonArray -> body
                is kotlinx.serialization.json.JsonObject -> body["collection"] as? kotlinx.serialization.json.JsonArray
                else -> null
            } ?: return null
            list.forEach { el ->
                runCatching { json.decodeFromJsonElement(Track.serializer(), el) }.getOrNull()?.let {
                    DurationCache.record(it.urn, maxOf(it.duration, it.full_duration ?: 0L))
                    out[it.urn.substringAfterLast(':')] = it
                }
            }
        }
        val result = ids.mapNotNull { out[it.removePrefix("soundcloud:tracks:")] }
        if (result.isEmpty()) return null
        if (result.size < ids.size) Logs.add("wave", "batch: ${result.size}/${ids.size} tracks")
        return result
    }

    @Volatile
    private var waveSeed: String? = null

    private suspend fun waveBatch(
        cursor: String?,
        limit: Int,
        seedTrack: String?,
        hideListened: Boolean?,
    ): Pair<List<Track>, String> {
        val url = buildString {
            if (seedTrack != null) {
                append("$API_BASE/recommendations/wave/from-track/${enc(seedTrack.substringAfterLast(':'))}?limit=$limit")
            } else {
                append("$API_BASE/recommendations/wave?limit=$limit")
            }
            cursor?.takeIf { it.isNotEmpty() }?.let { append("&cursor=${enc(it)}") }
            hideListened?.let { append("&hide_listened=${if (it) 1 else 0}") }
            append("&hide_liked=${if (Prefs.waveHideLiked) 1 else 0}")
            if (seedTrack == null) {
                if (Prefs.waveGenres.isNotEmpty()) append("&genres=${enc(Prefs.waveGenres.sorted().joinToString(","))}")
                if (Prefs.waveLanguages.isNotEmpty()) append("&languages=${enc(Prefs.waveLanguages.sorted().joinToString(","))}")
            }
        }
        val payload = getJson(url, WavePayload.serializer(), fresh = true)
        val ids = payload.tracks.map { it.id.content.removePrefix("soundcloud:tracks:") }
        val tracks = tracksByIds(ids) ?: coroutineScope {
            ids.map { id ->
                async {
                    kotlinx.coroutines.withTimeoutOrNull(20_000) {
                        runCatching { trackByUrn("soundcloud:tracks:$id") }.getOrNull()
                    }
                }
            }.awaitAll().filterNotNull()
        }
        val label = if (seedTrack != null) "from-track" else "user"
        Logs.add("wave", "$label ids=${payload.tracks.size} → tracks=${tracks.size}" + if (hideListened == false) " (+listened)" else "")
        return tracks to payload.cursor
    }

    suspend fun lyrics(urn: String): LyricsResponse? = if (urn.startsWith("youtube:tracks:")) YoutubeCaptions.load(urn.substringAfterLast(':')) else try {
        getJson("$API_BASE/lyrics/${enc(urn)}", LyricsResponse.serializer(), fresh = true)
    } catch (e: ApiHttpException) {
        if (e.code == 404) null else throw e
    }

    suspend fun recommendations(hideListened: Boolean): kotlinx.serialization.json.JsonElement =
        getJson(
            "$API_BASE/recommendations?hide_listened=${if (hideListened) 1 else 0}",
            kotlinx.serialization.json.JsonElement.serializer(),
            fresh = true,
        )

    suspend fun waveFeedback(cursor: String, negatives: Int, positives: Int): String? = withContext(IoDispatcher) {
        val payload = buildJsonObject {
            put("cursor", cursor)
            put("negatives", negatives)
            put("positives", positives)
        }.toString().let { HttpBody.json(it) }
        val res = Http.execute(HttpRequest("$API_BASE/recommendations/wave/feedback", "POST", sessionHeader(), payload, HttpProfile.API))
        if (!res.isSuccessful) null else runCatching {
            json.parseToJsonElement(res.text()).jsonObject["cursor"]
                ?.jsonPrimitive?.contentOrNull
        }.getOrNull()?.takeIf { it.isNotEmpty() }
    }

    suspend fun waveFromArtist(artistUrn: String, limit: Int = 30): List<Track> = runCatching {
        val id = enc(artistUrn.substringAfterLast(':'))
        val payload = getJson("$API_BASE/recommendations/wave/from-artist/$id?limit=$limit", WavePayload.serializer(), fresh = true)
        val ids = payload.tracks.map { it.id.content.removePrefix("soundcloud:tracks:") }
        Logs.add("wave", "from-artist ids=${ids.size}")
        tracksByIds(ids) ?: emptyList()
    }.getOrDefault(emptyList())

    suspend fun waveFromTrack(urn: String, limit: Int = 20, budgetMs: Long = 15_000): List<Track> {
        val res = runCatching {
            kotlinx.coroutines.withTimeoutOrNull(budgetMs) { waveBatch(null, limit, urn, null).first }
        }
        res.exceptionOrNull()?.let {
            if (it is kotlinx.coroutines.CancellationException) throw it
            Logs.add("wave", "from-track failed: ${it::class.simpleName} ${it.message?.take(80) ?: ""}")
        }
        val list = res.getOrNull()
        if (res.isSuccess && list == null) Logs.add("wave", "from-track: no answer in ${budgetMs / 1000}s")
        return list ?: emptyList()
    }

    suspend fun waveTracks(cursor: String? = null, limit: Int = 20): Pair<List<Track>, String> {
        if (cursor == LOCAL_RADIO_CURSOR) return localBatch(limit) to LOCAL_RADIO_CURSOR
        if (!cursor.isNullOrEmpty()) {
            val next = waveBatch(cursor, limit, waveSeed, null)
            if (next.first.isNotEmpty()) return next
            Logs.add("wave", "server wave ran out → local radio")
            return localBatch(limit) to LOCAL_RADIO_CURSOR
        }

        waveSeed = null
        val fresh = if (Prefs.waveFresh) null else false
        val first = runCatching { waveBatch(null, limit, null, fresh) }
        first.exceptionOrNull()?.let {
            if (it is kotlinx.coroutines.CancellationException) throw it
            Logs.add("wave", "failed: ${it::class.simpleName}: ${it.message?.take(120)} → local radio")
            waveBackup?.reset()
            val local = localBatch(limit)
            if (local.isNotEmpty()) return local to LOCAL_RADIO_CURSOR
            throw it
        }
        first.getOrNull()?.takeIf { it.first.isNotEmpty() }?.let { return it }

        if (nowMillis() - SessionState.lastRefreshAt > 10 * 60_000L) {
            val code = refreshSession()
            if (code == 200) {
                SessionState.lastRefreshAt = nowMillis()
                Logs.add("wave", "empty → session refreshed, retrying")
                runCatching { waveBatch(null, limit, null, fresh) }.getOrNull()
                    ?.takeIf { it.first.isNotEmpty() }?.let { return it }
            }
        }

        val withListened = runCatching { waveBatch(null, limit, null, false) }
        withListened.getOrNull()?.takeIf { it.first.isNotEmpty() }?.let { return it }

        val seed = waveBackup?.likeSeed()
        if (seed != null) {
            val fromTrack = runCatching { waveBatch(null, limit, seed, false) }
            fromTrack.getOrNull()?.takeIf { it.first.isNotEmpty() }?.let {
                waveSeed = seed
                return it
            }
        }

        Logs.add("wave", "server wave empty → local radio")
        waveBackup?.reset()
        return localBatch(limit) to LOCAL_RADIO_CURSOR
    }

    private suspend fun localBatch(limit: Int): List<Track> = waveBackup?.batch(limit) ?: emptyList()

    internal suspend fun cachedLibraryPage(kind: LibraryPages.ListKind, page: Int, sid: String): LibraryPages.Page? = withContext(IoDispatcher) {
        if (!Http.ready || sid != sessionId) return@withContext null
        val likes = kind == LibraryPages.ListKind.LIKES
        val offset = page * 50
        val path = if (likes) "/me/likes/tracks?limit=50&page=$page" else "/history?limit=50&offset=$offset"
        for (host in Endpoints.hostsFor(path)) {
            try {
                val request = HttpRequest(host + path, headers = listOf("x-session-id" to sid), profile = HttpProfile.API, cacheOnly = true)
                val response = Http.execute(request)
                if (!response.isSuccessful || response.header("vary").orEmpty().split(',').none { it.trim().equals("x-session-id", true) }) continue
                val text = response.text()
                if (sid != sessionId) return@withContext null
                if (likes) {
                    val batch = json.decodeFromString(PagedTracks.serializer(), text)
                    if (batch.snapshotReady) return@withContext LibraryPages.Page(batch.collection, batch.has_more)
                } else {
                    val batch = json.decodeFromString(HistoryPage.serializer(), text)
                    return@withContext LibraryPages.Page(batch.collection.map { it.toTrack() }, offset + batch.collection.size < batch.total)
                }
            } catch (e: kotlinx.coroutines.CancellationException) { throw e }
            catch (_: Exception) {}
        }
        null
    }

    suspend fun history(offset: Int = 0, limit: Int = 50, fresh: Boolean = false): HistoryPage {
        val session = sessionId
        return getJson("$API_BASE/history?limit=$limit&offset=$offset", HistoryPage.serializer(), fresh).also { entries ->
            if (limit == 50 && offset % limit == 0) LibraryPages.save(LibraryPages.ListKind.HISTORY, offset / limit,
                entries.collection.map { it.toTrack() }, offset + entries.collection.size < entries.total, session)
        }
    }

    suspend fun clearHistory() {
        val session = sessionId
        HistoryOutbox.clear { mutate("DELETE", "/history", null) }
        LibraryPages.save(LibraryPages.ListKind.HISTORY, 0, emptyList(), false, session)
    }

    suspend fun logout(sid: String): Unit = withContext(IoDispatcher) {
        runCatching {
            val res = Http.execute(
                HttpRequest("$CONTROL_BASE/auth/logout", "POST", listOf("x-session-id" to sid), HttpBody.EMPTY, HttpProfile.LOGOUT, forceNetwork = true),
            )
            Logs.add("auth", "logout → ${res.code}")
        }.onFailure { Logs.add("auth", "logout failed: ${it::class.simpleName}") }
    }

    suspend fun likedTracks(page: Int = 0, limit: Int = 50, fresh: Boolean = false, requireSnapshot: Boolean = false): PagedTracks {
        val session = sessionId
        return getReadyJson("$API_BASE/me/likes/tracks?limit=$limit&page=$page", PagedTracks.serializer(), fresh, requireSnapshot).also {
            if (limit == 50 && it.snapshotReady) LibraryPages.save(LibraryPages.ListKind.LIKES, page, it.collection, it.has_more, session)
        }
    }

    private fun jsonBody(text: String) = HttpBody.json(text)

    private val emptyBody get() = HttpBody.EMPTY

    suspend fun likeTrack(track: Track, session: String? = sessionId) {
        mutate("POST", "/likes/tracks/${enc(track.urn)}", jsonBody(json.encodeToString(Track.serializer(), track)), session)
    }

    internal suspend fun superlikes(offset: Int): SuperlikesPage =
        getJson("$API_BASE/superlikes?limit=200&offset=$offset", SuperlikesPage.serializer(), fresh = true)

    suspend fun setSuperlike(urn: String, enabled: Boolean, session: String): Boolean {
        val path = "/superlikes/${enc(urn)}"
        val body = if (enabled) mutate("POST", path, emptyBody, session) else mutate("DELETE", path, null, session)
        return json.decodeFromString(SuperlikeResult.serializer(), body).superliked
    }

    suspend fun unlikeTrack(urn: String, session: String? = sessionId) {
        mutate("DELETE", "/likes/tracks/${enc(urn)}", null, session)
    }

    suspend fun myPlaylists(page: Int = 0, limit: Int = 50, fresh: Boolean = false): PagedPlaylists =
        getReadyJson("$API_BASE/me/playlists?limit=$limit&page=$page", PagedPlaylists.serializer(), fresh)

    suspend fun playlistTracks(urn: String, page: Int = 0, limit: Int = 50, fresh: Boolean = false): PagedTracks =
        getReadyJson("$API_BASE/playlists/${enc(urn)}/tracks?limit=$limit&page=$page", PagedTracks.serializer(), fresh)

    suspend fun likedPlaylists(page: Int = 0, limit: Int = 50, fresh: Boolean = false): PagedPlaylists =
        getReadyJson("$API_BASE/me/likes/playlists?limit=$limit&page=$page", PagedPlaylists.serializer(), fresh)

    suspend fun likePlaylist(urn: String) {
        mutate("POST", "/likes/playlists/${enc(urn)}", emptyBody)
    }

    suspend fun unlikePlaylist(urn: String) {
        mutate("DELETE", "/likes/playlists/${enc(urn)}", null)
    }

    suspend fun authStatus(): AuthStatus =
        getJson("$API_BASE/auth/session", AuthStatus.serializer(), fresh = true)

    suspend fun me(fresh: Boolean = false): MeProfile =
        getJson("$API_BASE/me", MeProfile.serializer(), fresh)

    suspend fun latestRelease(ios: Boolean = false): ReleaseInfo? = withContext(IoDispatcher) {
        val repo = if (ios) "SoundCloud-iOS" else "SoundCloud-Android"
        runCatching {
            val res = Http.execute(
                HttpRequest(
                    "https://api.github.com/repos/okeydw/$repo/releases/latest",
                    headers = listOf("Accept" to "application/vnd.github+json"),
                    forceNetwork = true,
                ),
            )
            run {
                if (!res.isSuccessful) return@run null
                val obj = json.parseToJsonElement(res.text()).jsonObject
                val tag = obj["tag_name"]?.jsonPrimitive?.contentOrNull ?: return@run null
                val url = obj["html_url"]?.jsonPrimitive?.contentOrNull?.takeIf { it.startsWith("https://github.com/okeydw/$repo/releases/") } ?: "https://github.com/okeydw/$repo/releases"
                val notes = obj["body"]?.jsonPrimitive?.contentOrNull.orEmpty()
                val assets = (obj["assets"] as? kotlinx.serialization.json.JsonArray).orEmpty().mapNotNull { el ->
                    val a = el as? kotlinx.serialization.json.JsonObject ?: return@mapNotNull null
                    val name = a["name"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
                    val link = a["browser_download_url"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
                    val size = a["size"]?.jsonPrimitive?.contentOrNull?.toLongOrNull() ?: 0L
                    ApkAsset(name, link, size)
                }.filter { it.name.endsWith(if (ios) ".ipa" else ".apk", ignoreCase = true) && it.url.startsWith("https://github.com/okeydw/$repo/releases/download/") }
                ReleaseInfo(tag, url, assets, notes)
            }
        }.getOrNull()
    }

    suspend fun releaseChangelog(tag: String, lang: String, ios: Boolean = false): ChangelogRelease? = withContext(IoDispatcher) {
        val repo = if (ios) "SoundCloud-iOS" else "SoundCloud-Android"
        for (path in ChangelogParser.pathsForLanguage(lang)) {
            val parsed = runCatching {
                val res = Http.execute(
                    HttpRequest(
                        "https://raw.githubusercontent.com/okeydw/$repo/main/$path",
                        forceNetwork = true,
                    ),
                )
                if (!res.isSuccessful) return@runCatching null
                ChangelogParser.parseSection(res.text(), tag)
            }.getOrNull()
            if (parsed != null) return@withContext parsed
        }
        null
    }

    suspend fun linkClaim(claimToken: String, pull: Boolean): LinkClaim = withContext(IoDispatcher) {
        val sid = sessionId
        if (pull && sid == null) throw ApiHttpException(401, "not signed in")
        val payload = HttpBody.json(buildJsonObject { put("claimToken", claimToken) }.toString())
        val headers = if (pull && sid != null) listOf("x-session-id" to sid) else emptyList()
        Http.execute(HttpRequest("$CONTROL_BASE/auth/link/claim", "POST", headers, payload, forceNetwork = true)).let { res ->
            val body = res.text()
            if (!res.isSuccessful) throw ApiHttpException(res.code, body.take(200))
            val claim = json.decodeFromString(LinkClaim.serializer(), body)
            val expected = if (pull) "pull" else "push"
            if (claim.mode.isNotEmpty() && claim.mode != expected) {
                throw ApiHttpException(400, "link mode ${claim.mode}, expected $expected")
            }
            claim
        }
    }

    suspend fun linkCreate(push: Boolean): LinkCreate = withContext(IoDispatcher) {
        val sid = sessionId
        if (push && sid == null) throw ApiHttpException(401, "not signed in")
        val payload = HttpBody.json(buildJsonObject { put("mode", if (push) "push" else "pull") }.toString())
        val headers = if (push && sid != null) listOf("x-session-id" to sid) else emptyList()
        Http.execute(HttpRequest("$CONTROL_BASE/auth/link/create", "POST", headers, payload, forceNetwork = true)).let { res ->
            val body = res.text()
            if (!res.isSuccessful) throw ApiHttpException(res.code, body.take(200))
            json.decodeFromString(LinkCreate.serializer(), body)
        }
    }

    suspend fun linkStatus(id: String): LinkStatus = withContext(IoDispatcher) {
        Http.execute(HttpRequest("$CONTROL_BASE/auth/link/status?id=${enc(id)}", forceNetwork = true)).let { res ->
            val body = res.text()
            if (!res.isSuccessful) throw ApiHttpException(res.code, body.take(200))
            json.decodeFromString(LinkStatus.serializer(), body)
        }
    }

    suspend fun refreshSession(): Int = withContext(IoDispatcher) {
        val sid = sessionId ?: return@withContext 401
        runCatching {
            val res = Http.execute(
                HttpRequest("$CONTROL_BASE/auth/soundcloud/refresh", "POST", listOf("x-session-id" to sid), HttpBody.EMPTY, HttpProfile.REFRESH, forceNetwork = true),
            )
            if (!res.isSuccessful) {
                Logs.add("auth", "refresh HTTP ${res.code}: ${res.text().take(120)}")
            }
            res.code
        }.getOrElse {
            Logs.add("auth", "refresh failed: ${it::class.simpleName}")
            -1
        }
    }

    suspend fun sessionValid(): Boolean? = withContext(IoDispatcher) {
        val sid = sessionId ?: return@withContext false
        var uncertain = false
        var answered = false
        for (base in Endpoints.hostsFor("/auth/session")) {
            val valid = try {
                val res = Http.execute(HttpRequest("$base/auth/session", headers = listOf("x-session-id" to sid), profile = HttpProfile.API, forceNetwork = true))
                if (res.isSuccessful) MobileApiContract.sessionAuthenticated(res.text()) else null
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (_: Exception) { null }
            if (sid != sessionId) return@withContext null
            if (valid == true) return@withContext true
            if (valid == false) answered = true else uncertain = true
        }
        if (answered && !uncertain) false else null
    }

    suspend fun subscription(refresh: Boolean = false): Subscription =
        getJson(if (refresh) "$API_BASE/me/subscription?refresh=1" else "$API_BASE/me/subscription", Subscription.serializer(), fresh = refresh)

    internal suspend fun healthOk(node: String): Boolean = withContext(IoDispatcher) {
        val pro = node in ProRelay.nodes
        val host = if (pro) "api.scnative.dev" else Endpoints.hostOf(node)
        val req = HttpRequest("https://$host/health", headers = listOf(PROBE_HEADER to "1"),
            profile = HttpProfile.HEALTH, forceNetwork = true, queued = true, discardBody = true)
        val response = if (pro) MobileGateway.execute(node, req) else Http.engine.execute(req)
        response.isSuccessful && response.finalUrl == req.url
    }

    suspend fun catalogArtist(id: String): CatalogArtist =
        getJson("$API_BASE/artists/${enc(id)}", CatalogArtist.serializer())

    suspend fun catalogArtistTracks(id: String, role: String, sort: String, page: Int = 0, limit: Int = 30): PagedTracks =
        getJson("$API_BASE/artists/${enc(id)}/tracks?role=$role&sort=$sort&limit=$limit&page=$page", PagedTracks.serializer())

    suspend fun catalogArtistAlbums(id: String): List<ArtistAlbum> =
        getJson("$API_BASE/artists/${enc(id)}/albums", kotlinx.serialization.builtins.ListSerializer(ArtistAlbum.serializer()))

    suspend fun catalogAlbum(id: String): CatalogAlbum =
        getJson("$API_BASE/albums/${enc(id)}", CatalogAlbum.serializer())

    suspend fun listeningStats(period: String, fresh: Boolean = false): ListeningStats {
        val offset = utcOffsetMinutes()
        return getJson("$API_BASE/history/stats?period=$period&utcOffset=$offset", ListeningStats.serializer(), fresh)
    }

    suspend fun recapStatus(): RecapWindowStatus =
        getJson("$API_BASE/history/recap/status", RecapWindowStatus.serializer(), fresh = true)

    suspend fun yearRecap(year: Int? = null, fresh: Boolean = false): RecapResponse {
        val offset = utcOffsetMinutes()
        val y = year?.let { "&year=$it" }.orEmpty()
        return getJson("$API_BASE/history/recap?utcOffset=$offset$y", RecapResponse.serializer(), fresh)
    }

    suspend fun setRecapTwinVisibility(visible: Boolean): Boolean {
        val body = buildJsonObject { put("visible", visible) }
        return json.decodeFromString(RecapTwinVisibilityResponse.serializer(), mutate("POST", "/history/recap/twin-visibility", jsonBody(body.toString()))).visible
    }

    suspend fun userAura(urn: String): AuraInfo =
        getJson("$API_BASE/users/${enc(urn)}/aura", AuraInfo.serializer(), fresh = true)

    suspend fun setAura(id: String, hex: String?) {
        val body = buildJsonObject {
            put("aura_id", id)
            if (hex != null) put("custom_hex", hex)
        }
        mutate("PUT", "/me/aura", jsonBody(body.toString()))
    }

    suspend fun userNickStyle(urn: String): NickStyleInfo? =
        getJson("$API_BASE/users/${enc(urn)}/nick-style", NickStyleInfo.serializer().nullable, fresh = true)

    suspend fun saveNickStyle(style: NickStyleInfo): NickStyleInfo {
        val body = buildJsonObject {
            put("font_kind", style.font_kind)
            if (style.font_id != null) put("font_id", style.font_id) else put("font_id", JsonNull)
            put("gradient_colors", JsonArray(style.gradient_colors.map(::JsonPrimitive)))
            put("gradient_angle", style.gradient_angle)
            put("gradient_speed", style.gradient_speed)
            if (style.glow_color != null) put("glow_color", style.glow_color) else put("glow_color", JsonNull)
            put("glow_intensity", style.glow_intensity)
        }
        val raw = mutate("PUT", "/me/nick-style", jsonBody(body.toString()))
        return json.decodeFromString(NickStyleInfo.serializer(), raw)
    }

    suspend fun deleteNickStyle() {
        mutate("DELETE", "/me/nick-style", null)
    }

    suspend fun myCustomFonts(): List<CustomFontMeta> =
        getJson("$API_BASE/me/fonts", ListSerializer(CustomFontMeta.serializer()), fresh = true)

    suspend fun deleteCustomFont(fontId: String) {
        mutate("DELETE", "/me/fonts/${enc(fontId)}", null)
    }

    suspend fun userTag(urn: String): UserTagInfo? =
        getJson("$API_BASE/users/${enc(urn)}/tag", UserTagInfo.serializer().nullable, fresh = true)

    suspend fun myTags(): MyTagsResponse =
        getJson("$API_BASE/me/tags", MyTagsResponse.serializer(), fresh = true)

    suspend fun setMyActiveTag(tagId: String?): UserTagInfo? {
        val body = buildJsonObject {
            if (tagId != null) put("tag_id", tagId) else put("tag_id", JsonNull)
        }
        val raw = mutate("PUT", "/me/tag/active", jsonBody(body.toString()))
        return json.decodeFromString(UserTagInfo.serializer().nullable, raw)
    }

    suspend fun blockedArtists(): List<BlockedArtist> =
        getJson("$API_BASE/blocked-artists", BlockedList.serializer(), fresh = true).collection

    suspend fun blockArtist(entry: BlockedArtist) {
        val input = BlockInput(entry.name, entry.avatar_url, entry.sc_user_ids)
        mutate("PUT", "/blocked-artists/${entry.kind}/${enc(entry.id)}", jsonBody(json.encodeToString(BlockInput.serializer(), input)))
    }

    suspend fun unblockArtist(kind: String, id: String) {
        mutate("DELETE", "/blocked-artists/$kind/${enc(id)}", null)
    }

    suspend fun trackComments(urn: String, page: Int): LyricCommentsPage =
        getJson(API_BASE + "/tracks/" + enc(urn) + "/comments?page=" + page + "&limit=20", LyricCommentsPage.serializer())

    suspend fun postTrackComment(urn: String, text: String, timestampMs: Long?): LyricComment? {
        val payload = buildJsonObject {
            putJsonObject("comment") {
                put("body", text)
                put("timestamp", (timestampMs ?: 0L).coerceAtLeast(0L))
            }
        }
        val raw = mutate("POST", "/tracks/" + enc(urn) + "/comments", jsonBody(payload.toString()))
        if (raw.isBlank()) return null
        return runCatching { json.decodeFromString(LyricComment.serializer(), raw) }.getOrNull()
    }

    suspend fun lyricCandidates(query: String, duration: Long): List<LyricCandidate> =
        getJson(API_BASE + "/lyrics/candidates?q=" + enc(query) + "&duration=" + duration.coerceAtLeast(0),
            LyricCandidates.serializer()).candidates

    suspend fun savePersonalLyrics(urn: String, text: String, candidateId: Long?, plainFallback: String? = null): LyricsResponse {
        val payload = buildPersonalLyricsPayload(text, candidateId, plainFallback)
        val body = buildJsonObject {
            payload.syncedLrc?.let { put("syncedLrc", it) }
            payload.plainText?.let { put("plainText", it) }
            payload.lrclibId?.let { put("lrclibId", it) }
        }
        return json.decodeFromString(LyricsResponse.serializer(), mutate("PUT", "/lyrics/" + enc(urn) + "/own", jsonBody(body.toString())))
    }

    suspend fun removePersonalLyrics(urn: String) {
        mutate("DELETE", "/lyrics/" + enc(urn) + "/own", null)
    }

    suspend fun mobileAccess(): MobileAccess =
        getJson(API_BASE + "/me/mobile", MobileAccess.serializer(), fresh = true)

    suspend fun startMobileAccess(): MobileLink =
        json.decodeFromString(MobileLink.serializer(), mutate("POST", "/auth/mobile/link", jsonBody("{}")))

    suspend fun completeMobileAccess(id: String, code: String, state: String): MobileLinkStatus {
        val body = buildJsonObject {
            put("id", id)
            put("code", code)
            put("state", state)
        }
        return json.decodeFromString(MobileLinkStatus.serializer(), mutate("POST", "/auth/mobile/link/callback", jsonBody(body.toString())))
    }

    suspend fun mobileLinkStatus(id: String): String =
        getJson(API_BASE + "/auth/mobile/link/status?id=" + enc(id), MobileLinkStatus.serializer(), fresh = true).status

    suspend fun disconnectMobileAccess() {
        mutate("DELETE", "/auth/mobile", null)
    }

    suspend fun paySubscription(refresh: Boolean = false): PaySubscription = withContext(IoDispatcher) {
        val path = if (refresh) "/api/me/subscription?refresh=1" else "/api/me/subscription"
        Http.execute(
            HttpRequest("${Endpoints.serviceHosts("pay").first()}$path", headers = sessionHeader(), profile = HttpProfile.MUTATE, forceNetwork = true),
        ).let { res ->
            val body = res.text()
            if (!res.isSuccessful) throw ApiHttpException(res.code, body.take(200))
            json.decodeFromString(PaySubscription.serializer(), body)
        }
    }

    suspend fun webProfiles(urn: String): List<WebProfile> {
        val root = getReadyJson("$API_BASE/users/${enc(urn)}/web-profiles", kotlinx.serialization.json.JsonElement.serializer())
        return decodeWebProfiles(root)
    }

    internal fun decodeWebProfiles(root: kotlinx.serialization.json.JsonElement): List<WebProfile> {
        val arr = when (root) {
            is kotlinx.serialization.json.JsonArray -> root
            is kotlinx.serialization.json.JsonObject -> root["collection"] as? kotlinx.serialization.json.JsonArray
            else -> null
        } ?: throw IOException("Invalid artist links response")
        val profiles = arr.mapNotNull { runCatching { json.decodeFromJsonElement(WebProfile.serializer(), it) }.getOrNull() }
        if (arr.isNotEmpty() && profiles.isEmpty()) throw IOException("Invalid artist links response")
        return profiles
    }

    suspend fun isFollowing(me: String, urn: String): Boolean =
        getJson("$API_BASE/users/${enc(me)}/followings/${enc(urn)}", kotlinx.serialization.serializer<Boolean>(), fresh = true)

    suspend fun follow(urn: String) {
        mutate("PUT", "/me/followings/${enc(urn)}", emptyBody)
    }

    suspend fun unfollow(urn: String) {
        mutate("DELETE", "/me/followings/${enc(urn)}", null)
    }

    suspend fun dislikedIds(): List<String> =
        getJson("$API_BASE/dislikes/ids", DislikeIds.serializer()).ids

    suspend fun dislike(track: Track) {
        mutate("POST", "/dislikes/${enc(track.urn)}", jsonBody(json.encodeToString(Track.serializer(), track)))
    }

    suspend fun undislike(urn: String) {
        mutate("DELETE", "/dislikes/${enc(urn)}", null)
    }

    suspend fun createPlaylist(title: String, sharing: String, trackUrns: List<String>): CreatedPlaylist {
        val payload = buildJsonObject {
            put("playlist", buildJsonObject {
                put("title", title)
                put("sharing", sharing)
                if (trackUrns.isNotEmpty()) {
                    put("tracks", kotlinx.serialization.json.buildJsonArray {
                        trackUrns.forEach { urn -> add(buildJsonObject { put("urn", urn) }) }
                    })
                }
            })
        }.toString()
        val body = mutate("POST", "/playlists", jsonBody(payload))
        val obj = runCatching { json.parseToJsonElement(body).jsonObject }.getOrNull()
        val urn = obj?.get("urn")?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotEmpty() }
        val status = obj?.get("status")?.jsonPrimitive?.contentOrNull
        Logs.add("api", "playlist created: ${urn ?: status ?: "no urn in reply"}")
        return CreatedPlaylist(urn, status == "queued")
    }

    suspend fun setPlaylistSharing(urn: String, sharing: String) {
        val payload = buildJsonObject { put("sharing", sharing) }.toString()
        mutate("PUT", "/playlists/${enc(urn)}/sharing", jsonBody(payload))
    }

    suspend fun removeFromPlaylist(playlistUrn: String, trackUrn: String) {
        val payload = buildJsonObject { put("remove", trackUrn) }.toString()
        mutate("POST", "/playlists/${enc(playlistUrn)}/tracks", jsonBody(payload))
    }

    suspend fun deletePlaylist(urn: String) {
        mutate("DELETE", "/playlists/${enc(urn)}", null)
    }

    suspend fun reorderPlaylist(playlistUrn: String, order: List<String>) {
        val payload = buildJsonObject {
            put("order", kotlinx.serialization.json.JsonArray(order.map { kotlinx.serialization.json.JsonPrimitive(it) }))
        }.toString()
        mutate("POST", "/playlists/${enc(playlistUrn)}/tracks", jsonBody(payload))
    }

    suspend fun addToPlaylist(playlistUrn: String, trackUrn: String) {
        val payload = buildJsonObject { put("add", trackUrn) }.toString()
        mutate("POST", "/playlists/${enc(playlistUrn)}/tracks", jsonBody(payload))
    }

    suspend fun sendEvent(userUrn: String, trackUrn: String, type: String, positionPct: Double?) {
        val payload = buildJsonObject {
            put("scUserId", userUrn)
            put("scTrackId", trackUrn)
            put("eventType", type)
            if (positionPct != null) put("positionPct", positionPct)
        }.toString()
        mutate("POST", "/events", jsonBody(payload))
    }

    suspend fun renamePlaylist(urn: String, title: String) {
        val payload = buildJsonObject {
            put("playlist", buildJsonObject { put("title", title) })
        }.toString()
        mutate("PUT", "/playlists/${enc(urn)}", jsonBody(payload))
    }

    suspend fun waveform(rawUrl: String, bars: Int = 96): List<Float> = withContext(IoDispatcher) {
        val url = rawUrl
            .replace(Regex("\\.png(\\?.*)?$"), ".json$1")
            .replaceFirst("http://", "https://")
        val proxied = runCatching {
            val (n, v) = imageProxyTarget(url)
            val res = Http.execute(HttpRequest("$IMAGES_BASE/?t=${enc(v)}", headers = listOf(n to v), profile = HttpProfile.PROBE))
            if (res.isSuccessful) res.text() else null
        }.getOrNull()
        val body = proxied ?: runCatching {
            val res = Http.execute(HttpRequest(url, profile = HttpProfile.PROBE))
            if (res.isSuccessful) res.text() else null
        }.getOrNull() ?: throw IOException("waveform fetch failed")

        val wf = json.decodeFromString(WaveformJson.serializer(), body)
        val samples = wf.samples
        if (samples.isEmpty()) throw IOException("empty waveform")
        val max = samples.max().coerceAtLeast(1)
        (0 until bars).map { i ->
            val start = i * samples.size / bars
            val end = (((i + 1) * samples.size) / bars).coerceAtLeast(start + 1).coerceAtMost(samples.size)
            val avg = samples.subList(start, end).average().toFloat()
            (avg / max).coerceIn(0.08f, 1f)
        }
    }

    suspend fun postHistory(
        urn: String,
        title: String,
        artistName: String,
        artistUrn: String?,
        artworkUrl: String?,
        duration: Long,
        session: String? = sessionId,
    ): Unit = withContext(IoDispatcher) {
        require(!session.isNullOrBlank())
        val body = buildJsonObject {
            put("scTrackId", urn)
            put("title", title)
            put("artistName", artistName)
            put("artistUrn", artistUrn)
            put("artworkUrl", artworkUrl)
            put("duration", duration)
        }.toString().let { HttpBody.json(it) }
        val response = Http.execute(HttpRequest("$API_BASE/history", "POST", listOf("x-session-id" to session), body, discardBody = true))
        if (!response.isSuccessful) throw ApiHttpException(response.code, "History update failed")
        Unit
    }

    fun streamUrl(urn: String, hq: Boolean = false, goPlus: Boolean = false): String {
        val base = if (goPlus && Prefs.star) Endpoints.STREAM_STAR else STREAM_BASE
        val qs = if (hq) "?hq=true" else ""
        return "$base/stream/${enc(urn)}$qs"
    }

    fun streamAuth(url: String): Pair<String, String>? {
        val sid = sessionId ?: return null
        if (!Endpoints.trustedUrl(url)) return null
        val path = "/" + url.substringAfter("://").substringAfter('/', "")
        if (path.startsWith("/stream/") && !url.contains("ticket=")) return ticketedStream(url, path) to sid
        if (!path.startsWith("/download/") && !path.startsWith("/tracks/")) return null
        if (url.contains("session_id=")) return url to sid
        val sep = if (url.contains('?')) '&' else '?'
        return "$url${sep}session_id=${enc(sid)}" to sid
    }

    private fun ticketedStream(url: String, path: String): String {
        val host = url.substringAfter("://").substringBefore('/')
        val apiHost = if (host.startsWith("stream")) "api" + host.removePrefix("stream") else host
        val urn = path.removePrefix("/stream/").substringBefore('?')
        val query = path.substringAfter('?', "").split('&').filter { it.isNotEmpty() && !it.startsWith("session_id=") }.toMutableList()
        if (query.none { it.startsWith("quality=") }) {
            val hq = "hq=true" in query
            val quality = when {
                Prefs.star && hq -> "uq"
                Prefs.star -> "sq"
                else -> "hq"
            }
            if (quality != "sq" && !hq) query.add(0, "hq=true")
            query.add("quality=$quality")
        }
        return "https://$apiHost/tracks/$urn/stream?" + query.joinToString("&")
    }

    fun authorizedHeaders(url: String): Pair<String, List<Pair<String, String>>> {
        val auth = streamAuth(url) ?: return url to emptyList()
        return auth.first to listOf("x-session-id" to auth.second)
    }

    fun parseDownload(body: String): DownloadResponse? =
        runCatching { json.decodeFromString(DownloadResponse.serializer(), body) }.getOrNull()

    suspend fun streamProbe(urn: String): String = withContext(IoDispatcher) {
        runCatching {
            val (authUrl, headers) = authorizedHeaders(streamUrl(urn))
            val res = Http.execute(
                HttpRequest(authUrl, headers = headers + ("Range" to "bytes=0-15"), profile = HttpProfile.PROBE, forceNetwork = true),
            )
            val ct = res.header("content-type") ?: "?"
            val cl = res.header("content-length") ?: "?"
            val bytes = res.body.take(16).toByteArray()
            val hex = bytes.toHex()
            val ascii = bytes.map { b -> if (b in 32..126) b.toInt().toChar() else '.' }.joinToString("")
            "HTTP ${res.code} @${res.host} ct=$ct len=$cl\n$hex\n$ascii"
        }.getOrElse { "probe fail: ${it::class.simpleName}: ${it.message}" }
    }

    fun artworkUrl(raw: String?, size: String = "t500x500"): String? =
        raw?.replace("-large", "-$size")

    @OptIn(ExperimentalEncodingApi::class)
    fun imageProxyTarget(artworkUrl: String): Pair<String, String> =
        "X-Target" to Base64.Default.encode(artworkUrl.encodeToByteArray())

    private fun pathOf(url: String): String {
        val afterScheme = url.removePrefix("https://").removePrefix("http://")
        val slash = afterScheme.indexOf('/')
        return if (slash >= 0) afterScheme.substring(slash) else "/"
    }

    private suspend fun <T> getReadyJson(url: String, strategy: DeserializationStrategy<T>, fresh: Boolean = false, requireSnapshot: Boolean = false): T {
        if (Prefs.offline && !requireSnapshot) return getJson(url, strategy, fresh)
        val sid = sessionId
        return CatalogRead.awaitReady {
            if (sid != sessionId || requireSnapshot && Prefs.offline) throw kotlinx.coroutines.CancellationException("Library changed")
            getJson(url, strategy, fresh, requireSnapshot)
        }
    }

    suspend fun syncStatus(): AccountSyncStatus =
        getJson("$API_BASE/me/sync", AccountSyncStatus.serializer(), fresh = true)

    suspend fun recognize(req: RecognizeRequest): RecognizeResponse {
        val body = json.encodeToString(RecognizeRequest.serializer(), req)
        return json.decodeFromString(RecognizeResponse.serializer(), mutate("POST", "/recognize", jsonBody(body)))
    }

    suspend fun discoverCharts(window: String = "7d", limit: Int = 30): DiscoverChartResponse =
        getJson("$API_BASE/discover/charts?window=${enc(window)}&limit=$limit", DiscoverChartResponse.serializer(), fresh = true)

    suspend fun requestLyricsAlign(urn: String): LyricsAlignResponse =
        json.decodeFromString(LyricsAlignResponse.serializer(), mutate("POST", "/lyrics/${enc(urn)}/align", emptyBody))

    suspend fun enabledAuthProviders(): List<String> =
        getJson("$API_BASE/auth/providers", EnabledProvidersResponse.serializer(), fresh = true).providers

    suspend fun startProviderAuth(provider: String, mode: String): ProviderStartResult {
        val body = buildJsonObject { put("mode", mode) }.toString()
        return json.decodeFromString(
            ProviderStartResult.serializer(),
            mutate("POST", "/auth/providers/${enc(provider)}/start", jsonBody(body)),
        )
    }

    suspend fun providerAuthStatus(id: String): ProviderStatusResult =
        getJson("$API_BASE/auth/providers/status?id=${enc(id)}", ProviderStatusResult.serializer(), fresh = true)

    suspend fun completeSoundCloudMerge(loginRequestId: String, mode: String): CompleteMergeResult {
        val body = buildJsonObject {
            put("loginRequestId", loginRequestId)
            put("mode", mode)
        }.toString()
        return json.decodeFromString(
            CompleteMergeResult.serializer(),
            mutate("POST", "/auth/providers/soundcloud/complete-link", jsonBody(body)),
        )
    }

    suspend fun meAccount(): NativeAccountInfo =
        getJson("$API_BASE/me/account", NativeAccountInfo.serializer(), fresh = true)

    suspend fun updateProfile(username: String?, handle: String?): ProfileEditResult {
        val body = buildJsonObject {
            if (username != null) put("username", username)
            if (handle != null) put("handle", handle)
        }.toString()
        return json.decodeFromString(
            ProfileEditResult.serializer(),
            mutate("PATCH", "/me/profile", jsonBody(body)),
        )
    }

    suspend fun uploadProfileAvatar(dataBase64: String): ProfileEditResult {
        val body = buildJsonObject { put("dataBase64", dataBase64) }.toString()
        return json.decodeFromString(
            ProfileEditResult.serializer(),
            mutate("PUT", "/me/avatar", jsonBody(body)),
        )
    }

    suspend fun uploadProfileBanner(dataBase64: String): ProfileEditResult {
        val body = buildJsonObject { put("dataBase64", dataBase64) }.toString()
        return json.decodeFromString(
            ProfileEditResult.serializer(),
            mutate("PUT", "/me/banner", jsonBody(body)),
        )
    }

    suspend fun clearProfileBanner(): ProfileEditResult =
        json.decodeFromString(ProfileEditResult.serializer(), mutate("DELETE", "/me/banner", null))

    suspend fun unlinkAuthProvider(provider: String) {
        mutate("DELETE", "/me/account/providers/${enc(provider)}", null)
    }

    @OptIn(ExperimentalEncodingApi::class)
    private suspend fun <T> getJson(url: String, strategy: DeserializationStrategy<T>, fresh: Boolean = false, requireSnapshot: Boolean = false): T =
        withContext(IoDispatcher) {
            val sid = sessionId
            val path = pathOf(url)
            if (!Prefs.offline && Endpoints.relayMode == Endpoints.AUTO) {
                CoreGateway.get(path, sid, Endpoints.starApiActive, Endpoints.relayNodes)?.let { reply ->
                    ensureActive()
                    if (sid != sessionId) throw kotlinx.coroutines.CancellationException("Session changed")
                    reply.error?.let { throw IOException(it) }
                    val body = Base64.Default.decode(reply.body).decodeToString()
                    if (reply.status !in 200..299) {
                        if (reply.status == 401) SessionState.markExpired()
                        throw ApiHttpException(reply.status, body.take(2000), reply.header("retry-after")?.toLongOrNull())
                    }
                    MobileApiContract.collectionFailure(body, requireSnapshot)?.let { throw it }
                    return@withContext json.decodeFromString(strategy, body)
                }
            }
            val hosts = Endpoints.hostsFor(path)
            val firstMain = hosts.firstOrNull { !Endpoints.isStarApi(it) }
            var lastError: Exception? = null
            for (base in hosts) {
                val isStar = Endpoints.isStarApi(base)
                val full = base + path
                try {
                    val req = HttpRequest(full, headers = sessionHeader(), profile = HttpProfile.API, forceNetwork = fresh || !Prefs.offline, queued = true)
                    return@withContext Http.execute(req).let { res ->
                        val body = res.text()
                        if (sid != sessionId) throw kotlinx.coroutines.CancellationException("Session changed")
                        if (!res.isSuccessful) {
                            if (isStar && res.code == 403) {
                                throw IOException("star ${res.code}")
                            }
                            if (res.code == 401) SessionState.markExpired()
                            if (res.code in 400..499 || !MobileApiContract.retryHost(res.code, body)) {
                                throw ApiHttpException(res.code, body.take(2000), res.header("Retry-After")?.toLongOrNull())
                            }
                            throw IOException("API host ${res.code}")
                        }
                        MobileApiContract.collectionFailure(body, requireSnapshot)?.let { throw it }
                        if (!isStar && base != firstMain) {
                            Endpoints.relayNodeOf(base)?.let(Endpoints::useHealthyRelay) ?: Endpoints.commitApi(Endpoints.apiHosts.indexOf(base))
                        }
                        json.decodeFromString(strategy, body)
                    }
                } catch (e: ApiHttpException) {
                    throw e
                } catch (e: kotlinx.coroutines.CancellationException) {
                    throw e
                } catch (e: Exception) {
                    ensureActive()
                    lastError = e
                }
            }
            throw lastError ?: IOException("all API hosts unavailable")
        }

    private fun enc(s: String) = formEncode(s)
}


@kotlinx.serialization.Serializable
internal data class SuperlikesPage(val collection: List<SuperlikeEntry>, val next_href: String? = null)

@kotlinx.serialization.Serializable
internal data class SuperlikeEntry(val urn: String)

@kotlinx.serialization.Serializable
private data class SuperlikeResult(val superliked: Boolean)
