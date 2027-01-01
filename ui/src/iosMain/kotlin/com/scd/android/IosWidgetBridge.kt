package com.scd.android

import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.graphics.toArgb
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.usePinned
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import platform.Foundation.NSBundle
import platform.Foundation.NSData
import platform.Foundation.NSFileManager
import platform.Foundation.NSUserDefaults
import platform.Foundation.create
import platform.Foundation.writeToURL

@OptIn(ExperimentalForeignApi::class)
object IosWidgetBridge {
    var reload: () -> Unit = {}

    private const val DEFAULT_GROUP = "group.com.scd.ios"
    private const val ART = "widget_art.jpg"
    private const val PLAYLIST_ART = "widget_playlist_art.jpg"
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val json = Json { ignoreUnknownKeys = true }
    private var started = false
    private var artFor: Pair<String?, String?>? = null
    private var playlistArtFor: String? = null

    @Serializable
    private data class GenreEntry(val label: String, val share: Float, val color: Long)

    val group: String
        get() {
            val bundle = NSBundle.mainBundle
            val alt = (bundle.objectForInfoDictionaryKey("ALTAppGroups") as? List<*>)?.firstOrNull() as? String
            return alt ?: bundle.objectForInfoDictionaryKey("SoundCloudAppGroup") as? String ?: DEFAULT_GROUP
        }

    private data class Snapshot(
        val urn: String?,
        val title: String,
        val artist: String,
        val playing: Boolean,
        val art: String?,
        val accent: Int,
        val waveUrl: String?,
        val offline: Boolean,
        val position: Long,
        val duration: Long,
        val rate: Float,
        val stamp: Long,
        val waveActive: Boolean,
    )

    private fun snapshot() = Snapshot(
        NowPlaying.urn,
        PlayerHub.player?.currentTrack?.displayTitle ?: NowPlaying.title,
        NowPlaying.artist,
        NowPlaying.isPlaying,
        NowPlaying.artworkUri,
        Prefs.accent,
        NowPlaying.waveformUrl,
        Prefs.offline,
        NowPlaying.position,
        NowPlaying.duration,
        Prefs.playbackRate,
        nowMillis(),
        NowPlaying.urn?.let { u ->
            ShuffleQueue.isWave(u) || WaveFeedback.isOwned(u) || (NowPlaying.autoContinue && LocalRadio.trackRadioSeed == null)
        } ?: false,
    )

    private fun featuredPlaylist(): LocalPlaylist? {
        val visible = LocalPlaylists.visible
        if (visible.isEmpty()) return null
        return visible.firstOrNull { Prefs.playlistPinned(it.asPlaylist().urn) } ?: visible.firstOrNull()
    }

    @OptIn(FlowPreview::class)
    fun start() {
        if (started) return
        started = true
        scope.launch {
            snapshotFlow {
                val urn = NowPlaying.urn
                Triple(urn, NowPlaying.waveformUrl, (Prefs.offline || Health.noInternet) to urn?.let(Downloads::isDownloaded))
            }.collectLatest { (urn, url, _) ->
                if (urn == null) return@collectLatest
                val defaults = NSUserDefaults(suiteName = group)
                WaveCache.display(urn, url).collect { samples ->
                    if (NowPlaying.urn == urn) {
                        defaults.setObject(waveBars(samples, 56).map { it.toDouble() }, forKey = "wave")
                        defaults.setObject(urn, forKey = "waveUrn")
                        reload()
                    }
                }
            }
        }
        scope.launch {
            snapshotFlow {
                Triple(Library.soundprint.size, featuredPlaylist()?.id, featuredPlaylist()?.count ?: 0)
            }
                .debounce(500)
                .collectLatest { publishLibrary() }
        }
        scope.launch {
            var previous: Snapshot? = null
            snapshotFlow { snapshot() }
                .filter { current ->
                    val old = previous
                    val changed = old == null || old.copy(position = current.position, stamp = current.stamp) != current ||
                        kotlin.math.abs(current.position - old.position - (if (old.playing) (current.stamp - old.stamp) * old.rate else 0f)) > 3000
                    if (changed) previous = current
                    changed
                }
                .debounce(300)
                .collectLatest { publish(it) }
        }
    }

    private suspend fun publishLibrary() {
        val defaults = NSUserDefaults(suiteName = group)
        val genres = topGenres(Library.soundprint, 5)
        val energy = if (genres.isEmpty()) 0f else {
            val weight = genres.sumOf { it.share.toDouble() }.toFloat().coerceAtLeast(0.01f)
            (genres.sumOf { (genreEnergy(it.key) * it.share).toDouble() }.toFloat() / weight).coerceIn(0f, 1f)
        }
        val entries = genres.map { GenreEntry(it.label, it.share, it.color.toArgb().toLong() and 0xFFFFFFFFL) }
        defaults.setObject(json.encodeToString(ListSerializer(GenreEntry.serializer()), entries), forKey = "soundprint_genres")
        defaults.setDouble(energy.toDouble(), forKey = "soundprint_energy")
        defaults.setObject(Strings.get("widget_soundprint_name"), forKey = "soundprint_title")
        defaults.setObject(Strings.get("widget_wave_name"), forKey = "wave_title")
        defaults.setObject(Strings.get("widget_shazam_name"), forKey = "shazam_title")
        val pl = featuredPlaylist()
        if (pl != null) {
            val model = pl.asPlaylist()
            defaults.setObject(model.urn, forKey = "playlist_urn")
            defaults.setObject(pl.title, forKey = "playlist_title")
            defaults.setInteger(maxOf(pl.count, pl.tracks.size).toLong(), forKey = "playlist_count")
            val artSource = pl.tracks.firstOrNull { !it.artwork_url.isNullOrBlank() || Downloads.artPath(it.urn) != null }
            val artKey = "${model.urn}:${artSource?.urn.orEmpty()}:${artSource?.artwork_url.orEmpty()}"
            if (artKey != playlistArtFor) {
                val bytes = artSource?.let { artwork(it.urn, it.artwork_url) }
                withContext(Dispatchers.Default) { writeFile(PLAYLIST_ART, bytes) }
                defaults.setObject(if (bytes != null) PLAYLIST_ART else "", forKey = "playlist_art")
                playlistArtFor = artKey
            }
        } else {
            defaults.setObject("", forKey = "playlist_urn")
            defaults.setObject("", forKey = "playlist_title")
            defaults.setInteger(0L, forKey = "playlist_count")
            defaults.setObject("", forKey = "playlist_art")
            playlistArtFor = null
        }
        runCatching { reload() }
    }

    private fun publishMetadata(s: Snapshot): NSUserDefaults {
        val defaults = NSUserDefaults(suiteName = group)
        defaults.setObject(s.title, forKey = "title")
        defaults.setObject(s.artist, forKey = "artist")
        defaults.setBool(s.playing, forKey = "playing")
        defaults.setObject(s.urn ?: "", forKey = "urn")
        defaults.setDouble(s.position.toDouble(), forKey = "position")
        defaults.setDouble(s.duration.toDouble(), forKey = "duration")
        defaults.setDouble(s.rate.toDouble(), forKey = "rate")
        defaults.setDouble(s.stamp.toDouble() / 1000, forKey = "stamp")
        defaults.setObject(Strings.get("widget_idle"), forKey = "idle")
        defaults.setObject(Strings.get("widget_open"), forKey = "open")
        defaults.setObject(Strings.get("widget_wave_name"), forKey = "wave_title")
        defaults.setObject(Strings.get("widget_shazam_name"), forKey = "shazam_title")
        defaults.setObject(Strings.get("widget_soundprint_name"), forKey = "soundprint_title")
        defaults.setBool(s.waveActive, forKey = "wave_active")
        defaults.setInteger(s.accent.toLong() and 0xFFFFFFFFL, forKey = "accent")
        if ((s.urn to s.art) != artFor) defaults.setObject("", forKey = "art")
        runCatching { reload() }
        return defaults
    }

    private suspend fun publish(s: Snapshot) {
        val defaults = publishMetadata(s)
        val artKey = s.urn to s.art
        if (artKey != artFor) {
            val bytes = s.urn?.let { artwork(it, s.art) }
            withContext(Dispatchers.Default) { writeFile(ART, bytes) }
            defaults.setObject(if (bytes != null) ART else "", forKey = "art")
            defaults.setDouble(nowMillis().toDouble(), forKey = "artStamp")
            artFor = artKey
            runCatching { reload() }
        }
    }

    private suspend fun artwork(urn: String, art: String?): ByteArray? = withContext(IoDispatcher) {
        Downloads.artPath(urn)?.let { Fs.readAtomic(it) }?.let { return@withContext it }
        val raw = art ?: return@withContext null
        runCatching {
            if (raw.startsWith("/") || raw.startsWith("file:")) return@runCatching Fs.readAtomic(raw.removePrefix("file://"))
            val res = if (raw.contains("sndcdn.com")) {
                val big = Api.artworkUrl(raw) ?: raw
                val (n, v) = Api.imageProxyTarget(big)
                Http.execute(HttpRequest("${Api.IMAGES_BASE}/?t=${formEncode(v)}", headers = listOf(n to v)))
            } else {
                Http.execute(HttpRequest(raw))
            }
            res.body.takeIf { res.isSuccessful && it.isNotEmpty() }
        }.getOrElse { if (it is CancellationException) throw it; null }
    }

    private fun writeFile(name: String, bytes: ByteArray?) {
        val dir = NSFileManager.defaultManager.containerURLForSecurityApplicationGroupIdentifier(group) ?: return
        val url = dir.URLByAppendingPathComponent(name) ?: return
        if (bytes == null || bytes.isEmpty()) {
            NSFileManager.defaultManager.removeItemAtURL(url, error = null)
            return
        }
        val data = bytes.usePinned { NSData.create(bytes = it.addressOf(0), length = bytes.size.toULong()) }
        data.writeToURL(url, atomically = true)
    }

    fun saveResumption() {
        (PlayerHub.player as? IosPlayer)?.saveResumption(force = true)
    }

    fun markStopped() {
        saveResumption()
        NSUserDefaults(suiteName = group).setBool(false, forKey = "playing")
        runCatching { reload() }
    }

    fun command(name: String) {
        if (Together.isGuest && name != "open") {
            NowPlaying.openPlayerRequest = true
            return
        }
        val p = PlayerHub.player
        when (name) {
            "toggle" -> when {
                p == null || p.itemCount == 0 -> NowPlaying.openPlayerRequest = true
                p.isPlaying || p.playWhenReady -> p.pause()
                else -> p.play()
            }
            "next" -> p?.next()
            "previous" -> p?.previous()
            "open" -> NowPlaying.openPlayerRequest = true
            "recognize" -> NavEvents.openRecognize()
            "open_playlist" -> {
                featuredPlaylist()?.let { NavEvents.openPlaylist(it.asPlaylist().urn, it.title) }
            }
            "wave" -> {
                scope.launch {
                    val offline = Prefs.offline
                    val tracks = withContext(IoDispatcher) {
                        try {
                            if (offline) WaveState.tracks else Api.waveTracks(null).first
                        } catch (_: Exception) {
                            WaveState.tracks
                        }.filter { Playback.playable(it) && !it.hidden && (!offline || Playback.offlineReady(it)) }
                    }
                    val player = PlayerHub.player
                    if (player != null && tracks.isNotEmpty()) {
                        WaveFeedback.own(tracks)
                        Playback.play(player, tracks, tracks.first(), autoContinue = true, source = "wave")
                    } else {
                        NowPlaying.openPlayerRequest = true
                    }
                }
            }
            "playlist" -> {
                val pl = featuredPlaylist()
                if (pl == null) {
                    NowPlaying.openPlayerRequest = true
                    return
                }
                val urn = pl.asPlaylist().urn
                scope.launch {
                    val offline = Prefs.offline
                    val tracks = withContext(IoDispatcher) {
                        try {
                            Library.playlistPage(urn, 0, fresh = false, offline = offline).first
                        } catch (_: Exception) {
                            pl.tracks
                        }.filter { Playback.playable(it) && !it.hidden && (!offline || Playback.offlineReady(it)) }
                    }
                    val player = PlayerHub.player
                    if (player != null && tracks.isNotEmpty()) {
                        Playback.play(player, tracks, tracks.first(), source = urn)
                    } else {
                        NavEvents.openPlaylist(urn, pl.title)
                    }
                }
            }
        }
        if (p != null) NowPlaying.sync(p)
        publishMetadata(snapshot())
    }
}
