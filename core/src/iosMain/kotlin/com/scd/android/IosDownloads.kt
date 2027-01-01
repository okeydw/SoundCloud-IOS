package com.scd.android

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.Job
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json

actual object Downloads {
    actual val UPGRADE_KEY: String = "upgrade-quality"

    actual var downloaded by mutableStateOf(setOf<String>())
    actual var inProgress by mutableStateOf(setOf<String>())
    actual var queued by mutableStateOf(setOf<String>())
    actual var activeLists by mutableStateOf(setOf<String>())

    private val json = Json { ignoreUnknownKeys = true }
    private val index = LinkedHashMap<String, Track>()
    private val lock = Any()
    private val mutex = Mutex()
    private val artworkMutex = Mutex()
    private val qualityStore by lazy { IosKvStore("download_quality") }
    private var job: Job? = null
    private var upgradeJob: Job? = null
    private val pending = OfflineDownloadQueue()
    private val wake = Channel<Unit>(Channel.CONFLATED)
    private var current: PendingDownload? = null
    private var currentRequest: Job? = null
    private val validated = HashMap<String, Long>()
    private val revisions = HashMap<String, Int>()
    private val artPathCache = HashMap<String, String>()

    internal fun invalidateArtCache(urn: String) {
        locked(lock) { artPathCache.remove(urn) }
    }

    private val dir: String get() = Dirs.sub("downloads")
    private val indexPath: String get() = "$dir/index.json"

    fun init() {
        val list = runCatching {
            Fs.readAtomic(indexPath)?.decodeToString()?.let { json.decodeFromString(ListSerializer(Track.serializer()), it) }
        }.getOrNull().orEmpty()
        val audioFiles = if (list.isEmpty()) emptySet() else Fs.list(dir)
            .map { it.substringAfterLast('/') }
            .filter { it.substringAfterLast('.', "") in exts }
            .mapTo(HashSet()) { it.substringBeforeLast('.') }
        locked(lock) {
            index.clear()
            artPathCache.clear()
            list.forEach { if (base(it.urn) in audioFiles) index[it.urn] = it }
        }
        downloaded = locked(lock) { index.keys.toSet() }
    }

    private val unsafeFilename = Regex("[^A-Za-z0-9_-]")
    private fun base(urn: String) = urn.replace(unsafeFilename, "_")
    private val exts = listOf("mp3", "m4a", "ogg", "flac", "wav", "audio")
    private fun audioPath(urn: String): String {
        val prefix = "$dir/${base(urn)}"
        val extension = exts.firstOrNull { Fs.exists("$prefix.$it") } ?: "audio"
        return "$prefix.$extension"
    }
    private fun artFile(urn: String) = "$dir/${base(urn)}.jpg"

    private fun save() {
        val snapshot = locked(lock) { index.values.toList() }
        runCatching { Fs.writeAtomic(indexPath, json.encodeToString(ListSerializer(Track.serializer()), snapshot).encodeToByteArray()) }
    }

    actual fun isDownloaded(urn: String): Boolean = urn in downloaded

    actual fun tracks(): List<Track> = locked(lock) { index.values.toList() }.reversed()

    internal actual fun savedTrack(urn: String): Track? = locked(lock) { index[urn] }

    actual fun cachedQuality(urn: String): String? {
        if (!isDownloaded(urn)) return null
        val tier = Quality.parse(qualityStore.getString(urn, null)) ?: return null
        return "${tier.badge} ${audioPath(urn).substringAfterLast('.').uppercase()}"
    }

    actual suspend fun quality(urn: String): String? = cachedQuality(urn)

    actual fun enqueue(
        context: PlatformContext,
        tracks: List<Track>,
        playlistUrn: String?,
        playlistTitle: String?,
        listKey: String?,
    ) {
        locked(pending) {
            val fresh = tracks.distinctBy { it.urn }.filter { !isDownloaded(it.urn) && it.urn !in queued }
            if (fresh.isNotEmpty()) {
                fresh.forEach { pending.add(it, listKey) }
                queued = queued + fresh.map { it.urn }
                listKey?.let { activeLists = activeLists + it }
                wake.trySend(Unit)
                if (job == null) job = AppScope.scope.launch { drain() }
            }
        }
    }

    private suspend fun drain() {
        while (true) {
            var waitMs = 0L
            val next = locked(pending) {
                val now = monoNanos() / 1_000_000L
                pending.poll(now).also { item ->
                    if (item != null) current = item
                    else {
                        waitMs = pending.waitMillis(now) ?: 0L
                        if (waitMs == 0L) job = null
                    }
                }
            }
            if (next == null) {
                if (waitMs == 0L) return
                withTimeoutOrNull(waitMs) { wake.receive() }
                continue
            }
            val track = next.track
            val automatic = next.key == IosLikesAutoCache.KEY
            var retry = false
            try {
                if (automatic && (!Prefs.autoCacheLikes || Prefs.offline || PlatformHooks.meteredBlocked())) continue
                locked(pending) { inProgress = inProgress + track.urn }
                val revision = videoRevision(track.urn)
                val audio = try { downloadAudio(next) }
                catch (e: CancellationException) { currentCoroutineContext().ensureActive(); null }
                catch (_: Exception) { null }
                if (audio == null) {
                    retry = next.retryAt == 0L
                    if (!retry && automatic && !locked(pending) { next.cancelled }) DownloadFailures.record(track.urn)
                    Logs.add("download", "${track.title.take(30)}: " + if (retry) "deferred" else "failed after retry")
                    continue
                }
                val saved = mutex.withLock {
                    if (locked(pending) { next.cancelled } || revision != videoRevision(track.urn)) return@withLock false
                    storeAudio(track.urn, audio)
                    locked(lock) {
                        index[track.urn] = track
                        validated[track.urn] = maxOf(track.duration, track.full_duration ?: 0L, DurationCache.get(track.urn))
                    }
                    downloaded = downloaded + track.urn
                    save()
                    true
                }
                if (saved) {
                    if (automatic) DownloadFailures.clear(track.urn)
                    if (YouTubeImport.isYouTube(track.urn)) YoutubeCaptions.afterDownload(track.urn.removePrefix(YouTubeImport.PREFIX))
                    TrackVisuals.afterAudio(track)
                    WaveCache.prefetch(track.urn, track.waveform_url)
                    Logs.add("download", "${track.title.take(30)} ✓")
                    withTimeoutOrNull(8_000L) { saveArtwork(track) }
                }
            } catch (e: CancellationException) {
                currentCoroutineContext().ensureActive()
            } catch (e: Exception) {
                Logs.add("download", "${track.title.take(30)}: ${e::class.simpleName}")
            } finally {
                locked(pending) {
                    inProgress = inProgress - track.urn
                    current = null
                    val deferred = retry && pending.defer(next, monoNanos() / 1_000_000L)
                    if (!deferred) {
                        queued = queued - track.urn
                        val key = next.key
                        if (key != null && !pending.hasList(key)) activeLists = activeLists - key
                    }
                }
            }
        }
    }

    private suspend fun downloadAudio(item: PendingDownload): QualityAudio? = coroutineScope {
        val request = async(start = CoroutineStart.LAZY) {
            PlaybackPriority.yieldToPlayer()
            AudioTransfer().run { fetchAudio(item.track) }
        }
        val cancelled = locked(pending) {
            currentRequest = request
            item.cancelled
        }
        if (cancelled) request.cancel()
        try {
            request.await()
        } finally {
            locked(pending) { currentRequest = null }
        }
    }

    internal fun videoRevision(urn: String): Int = locked(lock) { revisions[urn] ?: 0 }

    internal suspend fun finishVideoDownload(urn: String, revision: Int, pinned: Boolean, commit: () -> Boolean): Boolean = mutex.withLock {
        Prefs.videoArtwork && isDownloaded(urn) == pinned && videoRevision(urn) == revision && commit()
    }

    private suspend fun fetchAudio(track: Track): QualityAudio? = withContext(IoDispatcher) {
        val wanted = QualityLadder.downloadWanted()
        val cached = StreamFiles.cached(track.urn)?.let { Fs.readAtomic(it) }
            ?.let { StreamFiles.prepare(track, it) }?.let { QualityAudio(it, ServedQuality.of(track.urn) ?: Quality.SQ) }
        if (cached != null && cached.tier.rank >= wanted.rank) cached else {
            val fresh = StreamFiles.audio(track, wanted)
            listOfNotNull(cached, fresh).maxByOrNull { it.tier.rank }
        }
    }

    internal actual suspend fun storeVisualArtwork(track: Track, pinned: Boolean): Boolean {
        if (pinned) return saveTrackCover(track)
        if (artPath(track.urn) != null) return true
        val dir = StreamFiles.visualDirectory(track.urn)
        Fs.mkdirs(dir)
        return saveArtwork(track, recover = true, explicitSave = true, target = "$dir/cover.jpg")
    }

    actual suspend fun saveTrackCover(track: Track): Boolean = withContext(IoDispatcher) {
        if (StreamFiles.sizeOf(artFile(track.urn)) > 0L) return@withContext true
        saveArtwork(track, recover = true, explicitSave = true)
    }

    @OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)
    private suspend fun saveArtwork(track: Track, recover: Boolean = false, explicitSave: Boolean = false, target: String = artFile(track.urn)): Boolean {
        val source = track.artwork_url?.takeIf { it.isNotBlank() } ?: if (recover && isScUrn(track.urn)) {
            try {
                val fresh = Api.trackByUrn(track.urn)
                fresh.artwork_url?.takeIf { it.isNotBlank() } ?: fresh.user?.avatar_url
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) { null }
        } else null
        val cached = StreamFiles.visualDirectory(track.urn) + "/cover.jpg"
        if (target != cached && Fs.exists(cached) && !Fs.exists(target) &&
            platform.Foundation.NSFileManager.defaultManager.copyItemAtPath(cached, target, null)) {
            PlaylistArt.trackSaved(track.urn)
            return true
        }
        val size = if (track.urn.startsWith("playlist-art:")) "t250x250" else "t500x500"
        val candidates = VideoCovers.thumbnails(track.copy(artwork_url = source), size).flatMap { url ->
            if (!ImageRoute.proxied(url)) return@flatMap listOf(Triple(url, emptyList<Pair<String, String>>(), true))
            val (name, value) = Api.imageProxyTarget(url)
            ImageRoute.candidates(url, formEncode(value)).map { candidate ->
                val direct = candidate == url
                Triple(candidate, if (direct) emptyList() else listOf(name to value), direct)
            }
        }
        for ((candidate, headers, direct) in candidates) {
            val response = try { Http.execute(HttpRequest(candidate, headers = headers, profile = HttpProfile.IMAGE)) }
                catch (e: CancellationException) { throw e }
                catch (e: Exception) {
                    if (!direct) ImageRoute.failed(candidate, e::class.simpleName ?: "error")
                    continue
                }
            if (!response.isSuccessful || response.body.isEmpty() || platform.UIKit.UIImage.imageWithData(response.body.toNSData()) == null) {
                if (!direct && response.code != 404) ImageRoute.failed(candidate, "HTTP ${response.code}")
                continue
            }
            if (!direct) ImageRoute.ok(candidate)
            if (!explicitSave && !Fs.exists(audioPath(track.urn))) return false
            return try {
                Fs.writeAtomic(target, response.body)
                invalidateArtCache(track.urn)
                if (target != cached) PlaylistArt.trackSaved(track.urn)
                true
            } catch (_: kotlinx.io.IOException) { false }
        }
        return false
    }

    private fun storeAudio(urn: String, audio: QualityAudio) {
        val target = "$dir/${base(urn)}.${StreamFiles.extFor(audio.bytes)}"
        Fs.writeAtomic(target, audio.bytes)
        locked(lock) { validated.remove(urn); revisions[urn] = (revisions[urn] ?: 0) + 1 }
        exts.map { "$dir/${base(urn)}.$it" }.filter { it != target }.forEach { Fs.delete(it) }
        qualityStore.edit().putString(urn, audio.tier.label).apply()
    }

    actual fun cancelList(context: PlatformContext, key: String) {
        if (key == UPGRADE_KEY) upgradeJob?.cancel()
        val request = locked(pending) {
            val active = current?.takeIf { it.key == key }
            active?.cancelled = true
            val gone = pending.cancel(key)
            wake.trySend(Unit)
            queued = queued - gone
            activeLists = activeLists - key
            if (active != null) currentRequest else null
        }
        request?.cancel()
    }

    actual suspend fun remove(urn: String) = removeAll(listOf(urn))

    actual suspend fun removeAll(urns: Collection<String>) = mutex.withLock {
        withContext(IoDispatcher) {
            urns.forEach { u ->
                exts.forEach { e -> Fs.delete("$dir/${base(u)}.$e") }
                OfflineCoverVideos.remove(u)
                YouTubePictures.remove(u)
                if (!Likes.isLiked(u)) {
                    Fs.delete(artFile(u))
                    deleteVersionedArt(u)
                    invalidateArtCache(u)
                }
                qualityStore.edit().remove(u).apply()
                locked(lock) { index.remove(u); validated.remove(u); revisions[u] = (revisions[u] ?: 0) + 1 }
            }
            save()
        }
        downloaded = downloaded - urns.toSet()
    }

    private fun deleteVersionedArt(urn: String) {
        val prefix = "${base(urn)}_art_"
        Fs.list(dir)
            .filter { it.substringAfterLast('/').startsWith(prefix) && it.endsWith(".jpg") }
            .forEach { Fs.delete(it) }
    }

    private fun latestVersionedArt(urn: String): String? {
        val prefix = "${base(urn)}_art_"
        return Fs.list(dir)
            .filter { it.substringAfterLast('/').startsWith(prefix) && it.endsWith(".jpg") }
            .maxOrNull()
    }

    actual fun artPath(urn: String): String? {
        locked(lock) { artPathCache[urn] }?.let { return it.ifEmpty { null } }
        val found = (if (LocalAudio.isLocal(urn)) latestVersionedArt(urn) else null)
            ?: artFile(urn).takeIf { Fs.exists(it) }
            ?: (StreamFiles.visualDirectory(urn) + "/cover.jpg").takeIf { Fs.exists(it) }
        locked(lock) {
            if (artPathCache.size > 6000) artPathCache.clear()
            artPathCache[urn] = found ?: ""
        }
        return found
    }

    @OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)
    suspend fun importLocal(sourcePath: String, fileName: String): Track? = mutex.withLock {
        withContext(IoDispatcher) {
            val fm = platform.Foundation.NSFileManager.defaultManager
            if (!fm.fileExistsAtPath(sourcePath)) return@withContext null
            val meta = readLocalAudioMeta(sourcePath)
            val ext = fileName.substringAfterLast('.', "").lowercase()
                .takeIf { it in exts } ?: "mp3"
            val title = meta.title.ifBlank { fileName.substringBeforeLast('.').ifBlank { "Audio" } }
            val artist = meta.artist.ifBlank { "Local" }
            val size = StreamFiles.sizeOf(sourcePath)
            val urn = LocalAudio.urnFor("$fileName|$size|${meta.durationMs}")
            locked(lock) { index[urn] }?.let { existing ->
                if (localPath(urn) != null) return@withContext existing
            }
            Fs.mkdirs(dir)
            val target = "$dir/${base(urn)}.$ext"
            exts.map { "$dir/${base(urn)}.$it" }.filter { it != target }.forEach { Fs.delete(it) }
            Fs.delete(target)
            val copied = fm.copyItemAtPath(sourcePath, target, null)
            if (!copied) return@withContext null
            val cover = meta.artwork?.let(::compressLocalCover)
            if (cover != null && cover.isNotEmpty()) {
                deleteVersionedArt(urn)
                Fs.delete(artFile(urn))
                Fs.writeAtomic("$dir/${base(urn)}_art_${nowMillis()}.jpg", cover)
                invalidateArtCache(urn)
            }
            val track = Track(
                urn = urn,
                title = title,
                duration = meta.durationMs.coerceAtLeast(0L),
                user = TrackUser(username = artist),
            )
            locked(lock) {
                index[urn] = track
                validated[urn] = track.duration
                revisions[urn] = (revisions[urn] ?: 0) + 1
            }
            downloaded = downloaded + urn
            save()
            track
        }
    }

    suspend fun updateTrackMetadata(urn: String, title: String, artist: String, artBytes: ByteArray?): Track? = mutex.withLock {
        withContext(IoDispatcher) {
            val current = locked(lock) { index[urn] } ?: return@withContext null
            if (artBytes != null && artBytes.isNotEmpty()) {
                val compressed = compressLocalCover(artBytes) ?: artBytes
                deleteVersionedArt(urn)
                Fs.delete(artFile(urn))
                Fs.writeAtomic("$dir/${base(urn)}_art_${nowMillis()}.jpg", compressed)
                invalidateArtCache(urn)
            }
            val updated = current.copy(
                title = title.trim().ifBlank { current.title },
                user = (current.user ?: TrackUser()).copy(username = artist.trim().ifBlank { current.displayArtist }),
            )
            locked(lock) {
                index[urn] = updated
                revisions[urn] = (revisions[urn] ?: 0) + 1
            }
            save()
            withContext(kotlinx.coroutines.Dispatchers.Main) { LocalAudio.metadataVersion++ }
            updated
        }
    }

    actual fun localPath(urn: String): String? = if (isDownloaded(urn)) audioPath(urn).takeIf { Fs.exists(it) } else null

    fun readyLocal(track: Track): String? = locked(lock) {
        val expected = maxOf(track.duration, track.full_duration ?: 0L, DurationCache.get(track.urn))
        localPath(track.urn)?.takeIf { validated[track.urn] == expected && Fs.exists(it) }
    }

    suspend fun playablePath(track: Track, forceCheck: Boolean = false, allowNetworkRepair: Boolean = true, onRepair: () -> Unit = {}): String? {
        if (LocalAudio.isLocal(track.urn)) return localPath(track.urn)
        if (forceCheck && (track.urn == NowPlaying.urn || track.urn in inProgress)) return null
        if (!forceCheck) readyLocal(track)?.let { return it }
        if (!isDownloaded(track.urn)) return null
        val revision = locked(lock) { revisions[track.urn] ?: 0 }
        val path = localPath(track.urn)?.takeIf { Fs.exists(it) } ?: return null
        val valid = withContext(IoDispatcher) {
            val bytes = Fs.readAtomic(path) ?: return@withContext null
            StreamFiles.prepare(track, bytes)?.let { it to (it !== bytes) }
        }
        if (valid?.second == false) return locked(lock) {
            if (!isDownloaded(track.urn) || (revisions[track.urn] ?: 0) != revision || !Fs.exists(path)) null
            else {
                validated[track.urn] = maxOf(track.duration, track.full_duration ?: 0L, DurationCache.get(track.urn))
                path
            }
        }
        val audio = if (valid == null) {
            if (Prefs.offline || !allowNetworkRepair) return null
            StreamFiles.audio(track, QualityLadder.downloadWanted()) ?: return null
        } else null
        return mutex.withLock {
            if (!isDownloaded(track.urn)) return@withLock null
            if (forceCheck && (track.urn == NowPlaying.urn || track.urn in inProgress)) return@withLock null
            if (locked(lock) { (revisions[track.urn] ?: 0) != revision }) return@withLock readyLocal(track)
            withContext(IoDispatcher) {
                currentCoroutineContext().ensureActive()
                if (audio != null) {
                    storeAudio(track.urn, audio)
                    WaveCache.prefetch(track.urn, track.waveform_url)
                    Logs.add("cache", "repaired ${track.urn}")
                } else if (valid?.second == true) {
                    Fs.writeAtomic(path, valid.first)
                    locked(lock) { revisions[track.urn] = revision + 1 }
                    Logs.add("cache", "repaired local audio ${track.urn}")
                }
            }
            if (audio != null || valid?.second == true) onRepair()
            locked(lock) { validated[track.urn] = maxOf(track.duration, track.full_duration ?: 0L, DurationCache.get(track.urn)) }
            localPath(track.urn)
        }
    }

    suspend fun repairCached() {
        val migration = IosKvStore("audio_integrity")
        if (migration.getInt("repair_revision", 0) >= 2) return
        var complete = true
        for (track in tracks()) {
            currentCoroutineContext().ensureActive()
            if (!isScUrn(track.urn)) continue
            if (track.urn == NowPlaying.urn || track.urn in inProgress) {
                complete = false
                continue
            }
            try {
                val allowNetwork = !Prefs.offline && !PlatformHooks.meteredBlocked()
                if (playablePath(track, forceCheck = true, allowNetworkRepair = allowNetwork) == null) complete = false
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                complete = false
                Logs.add("cache", "repair ${track.urn}: ${e::class.simpleName}")
            }
        }
        if (complete) migration.edit().putInt("repair_revision", 2).apply()
    }

    actual fun upgradeAll(context: PlatformContext, onResult: (Int) -> Unit) {
        if (Prefs.offline || upgradeJob?.isActive == true) return
        val wanted = QualityLadder.allowed(QualityLadder.upgradeWanted())
        val targets = tracks().filter {
            val known = cachedQuality(it.urn) ?: return@filter false
            isScUrn(it.urn) && Quality.fromLabel(known).rank < wanted.rank
        }
        onResult(targets.size)
        if (targets.isEmpty()) return
        locked(pending) { activeLists = activeLists + UPGRADE_KEY }
        upgradeJob = AppScope.scope.launch {
            try {
                for (track in targets.sortedBy { it.urn == NowPlaying.urn }) {
                    currentCoroutineContext().ensureActive()
                    if (Prefs.offline) break
                    if (track.urn == NowPlaying.urn) continue
                    val known = cachedQuality(track.urn) ?: continue
                    val current = Quality.fromLabel(known)
                    if (current.rank >= wanted.rank) continue
                    val revision = videoRevision(track.urn)
                    locked(pending) { inProgress = inProgress + track.urn }
                    try {
                        PlaybackPriority.yieldToPlayer()
                        val audio = TrackTurns.withTurn(TrackTurns.Priority.BULK) {
                            AudioTransfer().run { StreamFiles.fetchFor(track, above = current, wanted = wanted) }
                        } ?: continue
                        mutex.withLock {
                            currentCoroutineContext().ensureActive()
                            if (track.urn == NowPlaying.urn || !isDownloaded(track.urn) || revision != videoRevision(track.urn) || audio.tier.rank <= current.rank) return@withLock
                            storeAudio(track.urn, audio)
                            if (YouTubeImport.isYouTube(track.urn)) YoutubeCaptions.afterDownload(track.urn.removePrefix(YouTubeImport.PREFIX))
                            TrackVisuals.afterAudio(track)
                            WaveCache.prefetch(track.urn, track.waveform_url)
                            Logs.add("download", "${track.title.take(30)}: ${current.badge} → ${audio.tier.badge}")
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        Logs.add("download", "upgrade ${track.urn}: ${e::class.simpleName}")
                    } finally {
                        locked(pending) { inProgress = inProgress - track.urn }
                    }
                }
            } finally {
                locked(pending) { activeLists = activeLists - UPGRADE_KEY }
            }
        }
    }

    actual suspend fun backfillArt() {
        restoreArtwork()
    }

    suspend fun restoreArtwork(): Pair<Int, Int> = withContext(IoDispatcher) {
        artworkMutex.withLock {
            val session = Api.sessionId
            val missing = tracks().filter { StreamFiles.sizeOf(artFile(it.urn)) == 0L }
            var restored = 0
            for (track in missing) {
                currentCoroutineContext().ensureActive()
                if (Prefs.offline || PlatformHooks.meteredBlocked() || Api.sessionId != session) break
                saveArtwork(track, recover = true)
                if (StreamFiles.sizeOf(artFile(track.urn)) > 0L) restored++
            }
            restored to missing.size
        }
    }
}
