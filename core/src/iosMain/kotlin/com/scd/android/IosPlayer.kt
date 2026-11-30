package com.scd.android

import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import platform.AVFAudio.*
import platform.AVFoundation.*
import platform.CoreMedia.*
import platform.MediaPlayer.*
import platform.Foundation.NSNotification
import platform.Foundation.NSNotificationCenter
import platform.Foundation.NSNumber
import platform.Foundation.NSOperationQueue
import platform.Foundation.NSURL
import platform.UIKit.UIImage

@OptIn(ExperimentalForeignApi::class)
class IosPlayer : QueuePlayer {
    private enum class Reason { AUTO, SEEK, REPEAT, LIST, ERROR }

    private var av = AVQueuePlayer()
    private var overlapPlayer: AVQueuePlayer? = null
    private var preloadRate = SpeedPitch.RATE_DEFAULT
    private var overlapStartLeft = 0L
    private var overlapGain = 1f
    private val scope = MainScope()
    private val tracks = ArrayList<Track>()
    private var preItem: AVPlayerItem? = null
    private var preUrn: String? = null
    private var preIndex = -1
    private var preFile: String? = null
    private var streamPreload: Job? = null
    private var streamCandidate: String? = null
    private var preQuality: Quality? = null
    private var idleTicks = 0
    private var cur = 0
    private var pendingPos = 0L
    private var wantPlay = false
    private var loading = false
    private var hasFailed = false
    private var filePath: String? = null
    private var streamed = false
    private var forceFile = false
    private var analysisStreamFallback: String? = null
    private var activeItem: AVPlayerItem? = null
    private var retriedUrn: String? = null
    private var prefetchUrn: String? = null
    private var loadJob: Job? = null
    private var fillJob: Job? = null
    private var resumeRetries = 0
    private var skipped = 0
    private val alternativeTried = mutableSetOf<String>()
    private var recordedDuration: String? = null
    private val listeners = ArrayList<QueueListener>()

    private var evUrn: String? = null
    private var evPos = 0L
    private var evDur = 0L
    private var lastReportedUrn: String? = null
    private var historyRetryAt = 0L

    private var artUrn: String? = null
    private var artwork: MPMediaItemArtwork? = null
    private var lastSnapshot = ""
    private var ticks = 0
    private var interruptedWhilePlaying = false

    private var pendingReplay: Any? = null

    override var repeatMode: Int = Prefs.repeatMode.coerceIn(0, 2)
        set(value) {
            field = value
            Prefs.changeRepeatMode(value)
            MPRemoteCommandCenter.sharedCommandCenter().changeRepeatModeCommand.currentRepeatType = systemRepeat(value)
            configureEndAction(value)
            if (value == REPEAT_ONE) dropPreload()
            notifyChanged()
        }

    init {
        runCatching { AVAudioSession.sharedInstance().setCategory(AVAudioSessionCategoryPlayback, error = null) }
        av.automaticallyWaitsToMinimizeStalling = true
        configureEndAction(repeatMode)
        val center = NSNotificationCenter.defaultCenter
        center.addObserverForName(AVPlayerItemDidPlayToEndTimeNotification, null, NSOperationQueue.mainQueue) { n: NSNotification? ->
            val item = n?.`object` as? AVPlayerItem
            if (item != null && item == activeItem) onEnded()
        }
        center.addObserverForName(AVPlayerItemFailedToPlayToEndTimeNotification, null, NSOperationQueue.mainQueue) { n: NSNotification? ->
            val item = n?.`object` as? AVPlayerItem
            if (item != null && item == activeItem) onItemError("stalled")
        }
        center.addObserverForName(AVAudioSessionInterruptionNotification, null, NSOperationQueue.mainQueue) { n: NSNotification? ->
            val type = (n?.userInfo?.get(AVAudioSessionInterruptionTypeKey) as? NSNumber)?.unsignedLongValue
            if (type == 1uL) {
                interruptedWhilePlaying = isPlaying || (pendingReplay != null && wantPlay)
                overlapPlayer?.pause()
                sessionActive = false
            } else if (interruptedWhilePlaying) {
                interruptedWhilePlaying = false
                runCatching { AVAudioSession.sharedInstance().setActive(true, error = null) }
                if (wantPlay) play()
            }
        }
        remoteCommands()
        scope.launch { androidx.compose.runtime.snapshotFlow { Prefs.hideTitleArtists }.collect { updateNowPlaying() } }
        scope.launch { tick() }
        scope.launch {
            while (true) {
                if (overlapPlayer != null) {
                    mixOverlap()
                    av.volume = volumeAt(positionMs, durationMs)
                }
                delay(if (overlapPlayer == null) 250 else 50)
            }
        }
    }

    override val itemCount: Int get() = tracks.size
    override val currentIndex: Int get() = if (tracks.isEmpty()) 0 else cur
    override val nextIndex: Int get() = step(1)
    override val previousIndex: Int get() = step(-1)
    override val currentUrn: String? get() = tracks.getOrNull(cur)?.urn
    override fun urnAt(index: Int): String? = tracks.getOrNull(index)?.urn
    override fun trackAt(index: Int): Track? = tracks.getOrNull(index)
    override val isPlaying: Boolean get() = av.timeControlStatus == AVPlayerTimeControlStatusPlaying
    override val playWhenReady: Boolean get() = wantPlay
    override val failed: Boolean get() = hasFailed
    override val ready: Boolean get() = !loading && !hasFailed && av.currentItem?.status == AVPlayerItemStatusReadyToPlay
    override val idle: Boolean get() = tracks.isEmpty() || (av.currentItem == null && !loading)

    override val positionMs: Long
        get() {
            if (av.currentItem == null || loading) return pendingPos
            val s = CMTimeGetSeconds(av.currentTime())
            return if (s.isNaN() || s < 0) 0L else (s * 1000).toLong()
        }

    override val durationMs: Long
        get() {
            val item = av.currentItem
            val s = item?.let { CMTimeGetSeconds(it.duration) } ?: Double.NaN
            if (!s.isNaN() && !s.isInfinite() && s > 0) return (s * 1000).toLong()
            val t = tracks.getOrNull(cur) ?: return 0L
            return maxOf(DurationCache.get(t.urn), t.duration, t.full_duration ?: 0L).coerceAtLeast(0L)
        }

    override var shuffle: Boolean
        get() = ShuffleQueue.on
        set(value) {
            ShuffleQueue.set(this, value)
            notifyChanged()
        }

    private fun configureEndAction(mode: Int) {
        av.actionAtItemEnd = if (mode == REPEAT_ONE) AVPlayerActionAtItemEndPause else AVPlayerActionAtItemEndAdvance
    }

    private fun step(dir: Int): Int {
        if (tracks.isEmpty()) return -1
        val q = cur + dir
        return when {
            q in tracks.indices -> q
            repeatMode != REPEAT_OFF -> if (dir > 0) 0 else tracks.lastIndex
            else -> -1
        }
    }

    private fun rebuildOrder() {
        val index = nextIndex
        if (preItem != null && preUrn == urnAt(index)) preIndex = index else dropPreload()
    }

    override fun setTracks(tracks: List<Track>, index: Int, positionMs: Long) {
        forceFile = false
        noteTransition(Reason.LIST)
        this.tracks.clear()
        this.tracks.addAll(tracks)
        cur = index.coerceIn(0, (tracks.size - 1).coerceAtLeast(0))
        pendingPos = positionMs
        rebuildOrder()
        stopItem()
        hasFailed = false
        evUrn = currentUrn
        notifyChanged()
        scheduleFill()
    }

    override fun prepare() {
        if (tracks.isEmpty()) return
        if (av.currentItem == null && !loading || hasFailed) load()
    }

    private var sessionActive = false

    private fun activateSession() {
        if (sessionActive) return
        sessionActive = runCatching { AVAudioSession.sharedInstance().setActive(true, error = null) }.getOrDefault(false)
    }

    override fun play() {
        if (tracks.isEmpty()) return
        wantPlay = true
        activateSession()
        if (av.currentItem == null && !loading || hasFailed) load() else playAtRate()
        notifyChanged()
    }

    private var appliedRate = Float.NaN
    private var appliedPitchMode: String? = null
    private var activePitch: IosPitch? = null
    private var prePitch: IosPitch? = null

    private fun pitchAlgorithm(mode: String = Prefs.pitchMode) = if (mode == SpeedPitch.MODE_AUTO) {
        AVAudioTimePitchAlgorithmVarispeed
    } else {
        AVAudioTimePitchAlgorithmSpectral
    }

    private fun applySpeedPitch() {
        val rate = SpeedPitch.clampRate(Prefs.playbackRate)
        val mode = Prefs.pitchMode
        val cents = pitchCents()
        val pitch = activePitch
        val path = filePath
        val needsTap = (cents != 0f) != (pitch != null)
        val retry = pitch != null && pitch.failure != 0 && pitch.cents != cents
        if (path != null && av.currentItem != null && !loading && (needsTap || retry)) {
            pendingPos = positionMs
            dropPreload()
            startFile(path)
        } else {
            pitch?.cents = cents
        }
        if (appliedRate == rate && appliedPitchMode == mode) return
        val algorithm = pitchAlgorithm()
        av.currentItem?.audioTimePitchAlgorithm = algorithm
        if (wantPlay && pendingReplay == null && av.currentItem != null) av.playImmediatelyAtRate(rate)
        appliedRate = rate
        appliedPitchMode = mode
        updateNowPlaying()
    }

    private fun pitchCents(): Float = if (Prefs.pitchMode == SpeedPitch.MODE_MANUAL) {
        SpeedPitch.clampSemitones(Prefs.pitchSemitones) * 100f
    } else 0f

    private fun newPitch() = pitchCents().takeIf { it != 0f }?.let(::IosPitch)

    private fun playAtRate() {
        if (pendingReplay != null) return
        applySpeedPitch()
        av.playImmediatelyAtRate(SpeedPitch.clampRate(Prefs.playbackRate))
    }

    override fun pause() {
        wantPlay = false
        overlapPlayer?.pause()
        av.pause()
        notifyChanged()
    }

    override fun seekTo(positionMs: Long) {
        dropPreload()
        val item = av.currentItem
        if (item == null || loading) {
            pendingPos = positionMs
        } else if (pendingReplay != null) {
            seekForReplay(item, positionMs)
        } else {
            av.seekToTime(CMTimeMakeWithSeconds(positionMs / 1000.0, 1000))
        }
        notifyChanged()
    }

    override fun seekTo(index: Int, positionMs: Long) {
        if (index !in tracks.indices) return
        if (index == cur && av.currentItem != null && !hasFailed) {
            seekTo(positionMs)
            return
        }
        transition(index, Reason.SEEK, positionMs)
    }

    override fun next() {
        val n = nextIndex
        if (n >= 0) transition(n, Reason.SEEK, 0L)
    }

    override fun previous() {
        if (positionMs > 3_000L || previousIndex < 0) {
            seekTo(0L)
            return
        }
        transition(previousIndex, Reason.SEEK, 0L)
    }

    override fun addTracks(tracks: List<Track>) {
        if (tracks.isEmpty()) return
        val start = this.tracks.size
        this.tracks.addAll(tracks)
        if (start == cur + 1) dropPreload()
        notifyChanged()
    }

    override fun insert(index: Int, track: Track) = insertTracks(index, listOf(track))

    override fun insertTracks(index: Int, tracks: List<Track>) {
        if (tracks.isEmpty()) return
        val at = index.coerceIn(0, this.tracks.size)
        val wasEmpty = this.tracks.isEmpty()
        this.tracks.addAll(at, tracks)
        if (!wasEmpty && at <= cur) cur += tracks.size
        rebuildOrder()
        notifyChanged()
    }

    override fun removeAt(index: Int) {
        if (index !in tracks.indices) return
        tracks.removeAt(index)
        when {
            tracks.isEmpty() -> {
                cur = 0
                stopItem()
                wantPlay = false
            }
            index < cur -> cur--
            index == cur -> {
                cur = cur.coerceAtMost(tracks.size - 1)
                pendingPos = 0L
                load()
            }
        }
        rebuildOrder()
        notifyChanged()
    }

    override fun removeRange(from: Int, to: Int) {
        val a = from.coerceIn(0, tracks.size)
        val b = to.coerceIn(a, tracks.size)
        if (a == b) return
        val removingCurrent = cur in a until b
        repeat(b - a) { tracks.removeAt(a) }
        when {
            tracks.isEmpty() -> {
                cur = 0
                stopItem()
                wantPlay = false
            }
            cur >= b -> cur -= b - a
            removingCurrent -> {
                cur = a.coerceAtMost(tracks.size - 1)
                pendingPos = 0L
                load()
            }
        }
        rebuildOrder()
        notifyChanged()
    }

    override fun move(from: Int, to: Int) {
        if (from !in tracks.indices || to !in tracks.indices || from == to) return
        val t = tracks.removeAt(from)
        tracks.add(to, t)
        cur = when {
            from == cur -> to
            from < cur && to >= cur -> cur - 1
            from > cur && to <= cur -> cur + 1
            else -> cur
        }
        rebuildOrder()
        notifyChanged()
    }

    override fun addListener(listener: QueueListener) {
        listeners.add(listener)
    }

    override fun removeListener(listener: QueueListener) {
        listeners.remove(listener)
    }

    private fun notifyChanged() {
        Prefs.activateTrackEq(currentUrn)
        NowPlaying.sync(this)
        listeners.toList().forEach { runCatching { it.onChanged() } }
        updateNowPlaying()
    }

    private fun stopItem() {
        dropPreload()
        pendingReplay = null
        activeItem = null
        activePitch = null
        streamed = false
        loadJob?.cancel()
        loading = false
        av.pause()
        av.removeAllItems()
        preItem = null
        prePitch = null
        preUrn = null
        preIndex = -1
        preFile = null
    }

    private fun dropPreload() {
        streamPreload?.cancel()
        streamPreload = null
        streamCandidate = null
        preQuality = null
        val item = preItem ?: return
        val second = overlapPlayer
        if (second != null) {
            second.pause()
            second.removeAllItems()
            overlapPlayer = null
            overlapStartLeft = 0L
            overlapGain = 1f
            av.volume = volumeAt(positionMs, durationMs)
        } else if (av.items().contains(item)) av.removeItem(item)
        preItem = null
        prePitch = null
        preUrn = null
        preIndex = -1
        preFile = null
    }

    private fun preloadNext() {
        if (SleepTimer.endOfTrack || preItem != null || loading || av.currentItem == null || repeatMode == REPEAT_ONE) return
        val n = nextIndex
        val t = tracks.getOrNull(n) ?: return
        if (n == cur) return
        if (overlapEnabled() && (Dislikes.isDisliked(t.urn) ||
                AudioProfiles.playbackEnd(currentUrn, durationMs) - positionMs > Prefs.crossfadeSeconds * 1000L + 8_000)) return
        val (nextEq, settings) = Prefs.nextTrackPlayback(t.urn)
        val cents = if (settings.pitchMode == SpeedPitch.MODE_MANUAL) settings.semitones * 100f else 0f
        fun nextPitch() = cents.takeIf { it != 0f }?.let(::IosPitch)
        preloadRate = settings.rate
        val path = Downloads.readyLocal(t) ?: StreamFiles.readyCached(t)
        if (path != null) {
            val pitch = nextPitch()
            prepareNext(n, t, newItem(path, pitch, t.urn), path, pitch)
        } else if (overlapEnabled() && (Downloads.isDownloaded(t.urn) || !Prefs.offline) && streamCandidate != t.urn) {
            streamCandidate = t.urn
            val from = currentUrn
            val session = Api.sessionId
            streamPreload?.cancel()
            streamPreload = scope.launch {
                fun stillNext() = overlapEnabled() && wantPlay && currentUrn == from && Api.sessionId == session &&
                    nextIndex == n && urnAt(n) == t.urn && preItem == null
                val local = try {
                    Downloads.playablePath(t, allowNetworkRepair = false) ?: if (nextEq || cents != 0f || measureEnabled) StreamFiles.get(t) else null
                }
                    catch (e: kotlinx.coroutines.CancellationException) { throw e }
                    catch (_: Exception) { null }
                if (!stillNext()) return@launch
                if (local != null) {
                    val pitch = nextPitch()
                    prepareNext(n, t, newItem(local, pitch, t.urn), local, pitch)
                    return@launch
                }
                if (Prefs.offline || nextEq || cents != 0f || measureEnabled) return@launch
                val src = try { StreamFiles.streamingSource(t) }
                    catch (e: kotlinx.coroutines.CancellationException) { throw e }
                    catch (_: Exception) { null }
                if (src == null || !stillNext() || Prefs.offline) return@launch
                val item = AVPlayerItem.playerItemWithURL(src.first).also { it.audioTimePitchAlgorithm = pitchAlgorithm() }
                preQuality = src.second
                prepareNext(n, t, item, null, null)
            }
        }
    }

    private fun prepareNext(n: Int, t: Track, item: AVPlayerItem, path: String?, pitch: IosPitch?) {
        item.audioTimePitchAlgorithm = pitchAlgorithm(Prefs.nextTrackPlayback(t.urn).second.pitchMode)
        if (overlapEnabled()) {
            overlapPlayer = AVQueuePlayer().also {
                it.volume = 0f
                it.actionAtItemEnd = AVPlayerActionAtItemEndPause
                it.insertItem(item, afterItem = null)
            }
        } else {
            if (!av.canInsertItem(item, afterItem = av.currentItem)) return
            av.insertItem(item, afterItem = av.currentItem)
        }
        preItem = item
        prePitch = pitch
        preUrn = t.urn
        preIndex = n
        preFile = path
    }

    private fun advanceToPreloaded(reason: Reason = Reason.AUTO): Boolean {
        val item = preItem ?: return false
        val n = preIndex
        if (preUrn == null || urnAt(n) != preUrn) {
            dropPreload()
            return false
        }
        val second = overlapPlayer
        if (second != null) {
            if (second.currentItem != item || item.status != AVPlayerItemStatusReadyToPlay) {
                dropPreload()
                return false
            }
            av.pause()
            av.removeAllItems()
            av = second
            overlapPlayer = null
            overlapStartLeft = 0L
            overlapGain = 1f
            av.volume = volumeAt(positionMs, durationMs)
            configureEndAction(repeatMode)
        }
        val prevUrn = currentUrn
        val prevPos = evPos
        noteTransition(reason)
        cur = n
        Prefs.activateTrackEq(currentUrn)
        activeItem = item
        activePitch = prePitch
        streamed = preFile == null
        preQuality?.let { ServedQuality.record(tracks[n].urn, it) }
        preQuality = null
        streamCandidate = null
        forceFile = false
        filePath = preFile
        pendingPos = 0L
        recordedDuration = null
        retriedUrn = null
        preItem = null
        prePitch = null
        preUrn = null
        preIndex = -1
        preFile = null
        evUrn = currentUrn
        if (second == null && av.currentItem != item) {
            av.removeAllItems()
            av.insertItem(item, afterItem = null)
        }
        if (wantPlay) {
            if (second == null || av.timeControlStatus != AVPlayerTimeControlStatusPlaying ||
                av.rate != SpeedPitch.clampRate(Prefs.playbackRate)) playAtRate() else applySpeedPitch()
        }
        if (prevUrn != null && prevUrn != currentUrn) {
            if (reason == Reason.AUTO) WaveFeedback.positive(prevUrn)
            if (reason == Reason.SEEK && prevPos < 30_000L) WaveFeedback.negative(prevUrn)
        }
        val urn = currentUrn
        if (urn != null && Dislikes.isDisliked(urn) && nextIndex >= 0) {
            Logs.add("player", "disliked → skip")
            transition(nextIndex, Reason.SEEK, 0L)
            return true
        }
        notifyChanged()
        scheduleFill()
        return true
    }

    private fun transition(index: Int, reason: Reason, positionMs: Long) {
        if (reason == Reason.SEEK && positionMs == 0L && overlapStartLeft > 0L && index == preIndex && advanceToPreloaded(reason)) return
        forceFile = false
        val prevUrn = currentUrn
        val prevPos = evPos
        noteTransition(reason)
        cur = index
        pendingPos = positionMs
        evUrn = currentUrn
        load()
        if (reason != Reason.LIST && prevUrn != null && prevUrn != currentUrn) {
            if (reason == Reason.SEEK && prevPos < 30_000L) WaveFeedback.negative(prevUrn)
            if (reason == Reason.AUTO) WaveFeedback.positive(prevUrn)
        }
        val urn = currentUrn
        if (reason == Reason.AUTO && urn != null && Dislikes.isDisliked(urn) && nextIndex >= 0) {
            Logs.add("player", "disliked → skip")
            transition(nextIndex, Reason.SEEK, 0L)
            return
        }
        notifyChanged()
        scheduleFill()
    }

    private fun noteTransition(reason: Reason) {
        lastReportedUrn = null
        historyRetryAt = 0L
        val prev = evUrn
        val pos = evPos
        val dur = evDur
        evPos = 0L
        evDur = 0L
        if (prev == null || !isScUrn(prev)) return
        when (reason) {
            Reason.AUTO, Reason.REPEAT -> Events.fullPlay(prev)
            Reason.SEEK -> if (dur > 0L) {
                val pct = pos.toDouble() / dur
                if (pct >= 0.9) Events.fullPlay(prev) else Events.skip(prev, pct)
            }
            else -> {}
        }
    }

    private fun load() {
        val t = tracks.getOrNull(cur) ?: return
        Prefs.activateTrackEq(t.urn)
        stopItem()
        hasFailed = false
        loading = true
        recordedDuration = null
        filePath = null
        val local = Downloads.readyLocal(t) ?: StreamFiles.readyCached(t)
        if (local != null) {
            startFile(local)
            return
        }
        val urn = t.urn
        val session = Api.sessionId
        if (analysisStreamFallback != urn) analysisStreamFallback = null
        notifyChanged()
        loadJob = scope.launch {
            val path = try {
                val saved = Downloads.playablePath(t)
                suspend fun startStream(): Boolean {
                    if (Prefs.offline) return false
                    val source = try { StreamFiles.streamingSource(t) }
                    catch (e: kotlinx.coroutines.CancellationException) { throw e }
                    catch (_: Exception) { null }
                    if (currentUrn != urn || Api.sessionId != session) return true
                    if (source == null) return false
                    streamed = true
                    ServedQuality.record(urn, source.second)
                    startItem(AVPlayerItem.playerItemWithURL(source.first).also { it.audioTimePitchAlgorithm = pitchAlgorithm() })
                    return true
                }
                if (saved == null && !forceFile && !measureEnabled && StreamFiles.cached(urn) == null && startStream()) return@launch
                val file = saved ?: StreamFiles.get(t)
                if (file == null && measureEnabled && !Prefs.eqEnabled && (Prefs.pitchMode != SpeedPitch.MODE_MANUAL || Prefs.pitchSemitones == 0f) && analysisStreamFallback != urn) {
                    analysisStreamFallback = urn
                    if (startStream()) return@launch
                }
                file
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                Logs.add("player", "source ${e::class.simpleName}")
                null
            }
            if (currentUrn != urn || Api.sessionId != session) return@launch
            if (path != null) {
                startFile(path)
                return@launch
            }
            val copy = if (!Prefs.offline && Together.room == null && isScUrn(urn) && urn !in alternativeTried) {
                if (alternativeTried.size > 300) alternativeTried.clear()
                alternativeTried.add(urn)
                AlternativeUpload.find(t)
            } else null
            if (currentUrn != urn || Api.sessionId != session) return@launch
            if (copy != null && !Prefs.offline && Together.room == null) {
                val otherPath = try {
                    Downloads.playablePath(copy) ?: StreamFiles.get(copy)
                } catch (e: kotlinx.coroutines.CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Logs.add("player", "alternative source ${e::class.simpleName}")
                    null
                }
                if (currentUrn != urn || Api.sessionId != session) return@launch
                if (otherPath != null && Together.room == null && !Prefs.offline) {
                    alternativeTried.add(copy.urn)
                    Logs.add("player", "alternative upload $urn → ${copy.urn}")
                    noteTransition(Reason.LIST)
                    tracks[cur] = copy
                    Prefs.activateTrackEq(copy.urn)
                    evUrn = copy.urn
                    pendingPos = pendingPos.coerceIn(0L, maxOf(copy.duration, copy.full_duration ?: 0L))
                    startFile(otherPath)
                    Toasts.show(Strings.get("playing_another_upload").replace("%1\$s", copy.title))
                    return@launch
                }
            }
            trackFailed("no source")
        }
    }

    private fun newItem(path: String, pitch: IosPitch?, urn: String?): AVPlayerItem =
        AVPlayerItem.playerItemWithURL(NSURL.fileURLWithPath(path)).also {
            it.audioTimePitchAlgorithm = pitchAlgorithm()
            IosEq.attach(it, pitch, urn)
        }

    private fun startFile(path: String) {
        activePitch = newPitch()
        filePath = path
        streamed = false
        startItem(newItem(path, activePitch, currentUrn))
    }

    private fun startItem(item: AVPlayerItem) {
        pendingReplay = null
        activeItem = item
        av.removeAllItems()
        av.insertItem(item, afterItem = null)
        av.volume = volumeAt(pendingPos, durationMs)
        loading = false
        if (pendingPos > 0L) {
            av.pause()
            seekForReplay(item, pendingPos)
        } else if (wantPlay) playAtRate()
        notifyChanged()
    }

    private fun onItemError(detail: String) {
        val urn = currentUrn
        val pos = positionMs
        Logs.add("player", detail)
        if (streamed) {
            forceFile = true
            pendingPos = pos
            load()
            return
        }
        stopItem()
        if (urn != null && filePath != null && !Downloads.isDownloaded(urn) && retriedUrn != urn) {
            retriedUrn = urn
            StreamFiles.drop(urn)
            pendingPos = pos
            load()
            return
        }
        trackFailed(detail)
    }

    private fun prefetchNext() {
        if (Prefs.offline || positionMs < 5_000L) return
        val next = tracks.getOrNull(nextIndex) ?: return
        if (next.urn == prefetchUrn || next.urn == currentUrn || Downloads.isDownloaded(next.urn)) return
        prefetchUrn = next.urn
        scope.launch { runCatching { StreamFiles.get(next) } }
    }

    private fun trackFailed(detail: String) {
        loading = false
        val n = nextIndex
        if (n >= 0 && n != cur && skipped < 3) {
            skipped++
            Logs.add("player", "track won't play → next")
            transition(n, Reason.ERROR, 0L)
            return
        }
        skipped = 0
        hasFailed = true
        wantPlay = false
        av.pause()
        Logs.add("player", detail)
        notifyChanged()
    }

    private fun isShortStream(duration: Long): Boolean {
        if (!streamed || duration <= 0) return false
        val track = tracks.getOrNull(cur) ?: return false
        val expected = maxOf(track.duration, track.full_duration ?: 0L, DurationCache.get(track.urn))
        return AudioCompleteness.rejection(duration, 0, expected) != null
    }

    private fun seekForReplay(item: AVPlayerItem, position: Long) {
        val request = Any()
        pendingReplay = request
        pendingPos = position
        val target = CMTimeMakeWithSeconds(position / 1000.0, 1000)
        val zero = CMTimeMake(0, 1)
        av.seekToTime(target, toleranceBefore = zero, toleranceAfter = zero) { finished ->
            scope.launch {
                if (pendingReplay !== request) return@launch
                pendingReplay = null
                if (activeItem != item) return@launch
                if (!finished || av.currentItem != item) {
                    load()
                    return@launch
                }
                av.volume = volumeAt(positionMs, durationMs)
                if (wantPlay && !interruptedWhilePlaying) playAtRate()
                notifyChanged()
            }
        }
    }

    private fun onEnded() {
        idleTicks = 0
        if (pendingReplay != null) return
        val endedAt = activeItem?.let { CMTimeGetSeconds(it.currentTime()) } ?: 0.0
        if (streamed && isShortStream((endedAt * 1000).toLong())) {
            onItemError("short network preview")
            return
        }
        if (SleepTimer.endOfTrack || SleepTimer.due()) {
            SleepTimer.cancel()
            pause()
            stopItem()
            pendingPos = 0L
            return
        }
        if (repeatMode == REPEAT_ONE) {
            noteTransition(Reason.REPEAT)
            evUrn = currentUrn
            pendingPos = 0L
            val item = av.currentItem
            if (item != null && item == activeItem) seekForReplay(item, 0L) else load()
            return
        }
        if (advanceToPreloaded()) return
        val n = nextIndex
        if (n >= 0) {
            transition(n, Reason.AUTO, 0L)
        } else {
            wantPlay = false
            pendingPos = 0L
            av.pause()
            av.removeAllItems()
            notifyChanged()
        }
    }

    private fun volumeAt(position: Long, duration: Long): Float {
        val left = if (duration > 0) (duration - position).coerceAtLeast(0L) else -1L
        val timer = SleepTimer.gain(trackLeftMs = left)
        return timer * overlapGain
    }

    private fun overlapEnabled() = Prefs.crossfade && repeatMode != REPEAT_ONE &&
        !SleepTimer.endOfTrack && Together.room == null

    private fun mixOverlap() {
        if (preItem != null && (overlapEnabled() != (overlapPlayer != null) || preUrn != urnAt(nextIndex))) {
            dropPreload()
        }
        val second = overlapPlayer ?: return
        val item = preItem ?: return
        val left = AudioProfiles.playbackEnd(currentUrn, durationMs) - positionMs
        val seconds = CMTimeGetSeconds(item.duration)
        if (!seconds.isFinite() || seconds <= 0 || item.status != AVPlayerItemStatusReadyToPlay) return
        val nextDuration = (seconds * 1000).toLong()
        val track = tracks.getOrNull(preIndex) ?: return
        if (preFile == null && AudioCompleteness.rejection(nextDuration, 0, track.displayDuration) != null) {
            dropPreload()
            streamCandidate = track.urn
            return
        }
        val window = minOf(Prefs.crossfadeSeconds * 1000L, durationMs / 3, nextDuration / 3)
        if (left <= 0 || av.currentItem == null) return
        val finishingOverlap = overlapStartLeft > 0L && left <= 150L
        if (!wantPlay || (!isPlaying && !finishingOverlap) || (left > window && overlapStartLeft == 0L)) {
            if (second.rate != 0f) second.pause()
            return
        }
        if (overlapStartLeft == 0L && second.rate == 0f && Prefs.skipEdgeSilence) {
            val lead = AudioProfiles.get(track.urn)?.takeIf { it.matches(nextDuration) }?.lead ?: 0L
            if (lead > 0L && CMTimeGetSeconds(second.currentTime()) < (lead - 250L) / 1000.0)
                second.seekToTime(CMTimeMakeWithSeconds(lead / 1000.0, 1000))
        }
        val rate = preloadRate
        if (second.rate != rate) second.playImmediatelyAtRate(rate)
        if (second.timeControlStatus != AVPlayerTimeControlStatusPlaying) return
        if (overlapStartLeft == 0L) overlapStartLeft = left
        val progress = (1f - left.toFloat() / overlapStartLeft).coerceIn(0f, 1f)
        overlapGain = crossfadeGain(1f - progress, Prefs.crossfadeCurve)
        second.volume = SleepTimer.gain(trackLeftMs = left) * crossfadeGain(progress, Prefs.crossfadeCurve)
    }

    private val measureEnabled get() = Prefs.normalizeVolume || Prefs.skipEdgeSilence
    private var measuredUrn: String? = null
    private var measuredFile: String? = null
    private var measuredNext: String? = null
    private var analysis: Job? = null

    private fun refreshAnalysis() {
        val urn = if (measureEnabled) currentUrn else null
        val path = if (urn != null) filePath else null
        val nextPath = if (urn != null) preFile else null
        if (urn == measuredUrn && path == measuredFile && nextPath == measuredNext) return
        analysis?.cancel()
        measuredUrn = urn
        measuredFile = path
        measuredNext = nextPath
        if (urn == null || path == null) return
        val next = preUrn
        analysis = scope.launch {
            try {
                measureIosAudio(urn, path)
                if (next != null && nextPath != null) measureIosAudio(next, nextPath)
            } catch (e: kotlinx.coroutines.CancellationException) { throw e }
            catch (e: Exception) { Logs.add("audio", "analysis: " + e::class.simpleName) }
        }
    }

    private suspend fun tick() {
        while (true) {
            delay(250)
            if (SleepTimer.due()) {
                SleepTimer.cancel()
                pause()
            }
            if (SleepTimer.endOfTrack && preItem != null) dropPreload()
            av.volume = volumeAt(positionMs, durationMs)
            if (streamed && ((measureEnabled && analysisStreamFallback != currentUrn) || Prefs.eqEnabled || (Prefs.pitchMode == SpeedPitch.MODE_MANUAL && Prefs.pitchSemitones != 0f))) {
                pendingPos = positionMs
                forceFile = true
                load()
            }
            val pitch = activePitch
            if (pitch != null && pitch.failure != 0 && !pitch.reported) {
                pitch.reported = true
                Logs.add("player", "independent pitch unavailable for this track: AudioUnit ${pitch.failure}")
                Toasts.show(Strings.get("pitch_processing_failed"))
            }
            applySpeedPitch()
            val item = av.currentItem
            if (item != null && !loading) {
                if (item.status == AVPlayerItemStatusFailed) {
                    onItemError(item.error?.localizedDescription ?: "failed")
                } else if (item.status == AVPlayerItemStatusReadyToPlay && recordedDuration != currentUrn) {
                    val length = CMTimeGetSeconds(item.duration)
                    if (length.isFinite() && length > 0) {
                        if (isShortStream((length * 1000).toLong())) {
                            onItemError("short network preview")
                            continue
                        }
                        tracks.getOrNull(cur)?.let(TrackVisuals::afterAudio)
                        recordedDuration = currentUrn
                        DurationCache.record(currentUrn, (length * 1000).toLong())
                    }
                }
            }
            refreshAnalysis()
            val playing = isPlaying
            if (Prefs.skipEdgeSilence && playing && !loading) {
                AudioProfiles.get(currentUrn)?.jump(positionMs, durationMs)?.let { target ->
                    val t = CMTimeMakeWithSeconds(target / 1000.0, 1000)
                    val zero = CMTimeMake(0, 1)
                    av.seekToTime(t, toleranceBefore = zero, toleranceAfter = zero)
                }
            }
            if (wantPlay && !loading && !hasFailed && tracks.isNotEmpty() && av.currentItem == null) {
                if (++idleTicks >= 3) onEnded()
            } else {
                idleTicks = 0
            }
            if (preItem != null && (preUrn != urnAt(nextIndex) || repeatMode == REPEAT_ONE)) dropPreload()
            if (playing) preloadNext()
            if (playing) {
                resumeRetries = 0
                skipped = 0
                if (currentUrn == evUrn) {
                    evPos = positionMs
                    evDur = durationMs
                }
                watchHistory()
                prefetchNext()
            }
            val snap = "$playing|$cur|${tracks.size}|$hasFailed|$loading|$ready|${durationMs > 0}"
            ticks++
            if (snap != lastSnapshot) {
                lastSnapshot = snap
                notifyChanged()
            } else if (ticks % 4 == 0) {
                updateNowPlaying()
            }
        }
    }

    private fun watchHistory() {
        val t = tracks.getOrNull(cur) ?: return
        if (t.urn == lastReportedUrn || !isScUrn(t.urn) || nowMillis() < historyRetryAt) return
        val pos = positionMs
        val dur = durationMs
        if (pos >= 30_000L || (dur > 0L && pos >= dur / 2)) {
            if (Api.sessionId != null) {
                try {
                    HistoryOutbox.record(t)
                    lastReportedUrn = t.urn
                } catch (_: Exception) {
                    historyRetryAt = nowMillis() + 15_000
                    Logs.add("history", "local save postponed")
                }
            }
        }
    }

    private fun scheduleFill() {
        fillJob?.cancel()
        fillJob = scope.launch { runCatching { fillQueue() } }
    }

    private suspend fun fillQueue() {
        if (Prefs.offline || repeatMode == REPEAT_ONE) return
        val urn = currentUrn ?: return
        val wave = WaveFeedback.isOwned(urn)
        if (repeatMode == REPEAT_ALL && !wave) return
        val tail = if (wave) 5 else 2
        if (tracks.isEmpty() || cur < tracks.size - tail) return
        val existing = tracks.map { it.urn }.toSet()
        fun usable(list: List<Track>) = list.filter {
            it.urn !in existing && (!it.unavailable || Prefs.playBlocked) && !it.hidden
        }
        var add = emptyList<Track>()
        var source = ""
        if (LocalRadio.trackRadioSeed != null) {
            add = usable(LocalRadio.trackBatch(20))
            source = "track radio"
        }
        if (add.isEmpty() && wave && !WaveState.loading) {
            WaveState.loading = true
            add = try {
                usable(runCatching { WaveState.more() }.getOrDefault(emptyList()))
            } finally {
                WaveState.loading = false
            }
            source = "wave cursor"
        }
        if (add.isEmpty()) {
            add = usable(Api.waveFromTrack(urn))
            source = "wave from track"
        }
        if (add.isEmpty()) {
            add = usable(runCatching { Api.relatedTracks(urn, 20).collection }.getOrDefault(emptyList()))
            source = "related"
        }
        if (add.isEmpty()) {
            add = usable(withContext(IoDispatcher) { ScAnon.related(urn, 20) })
            source = "soundcloud related"
        }
        if (add.isEmpty() || currentUrn != urn) return
        Logs.add("queue", "autopilot +${add.size} from $source")
        withContext(Dispatchers.Main) { addTracks(add) }
    }

    private fun systemRepeat(value: Int): MPRepeatType = when (value) {
        REPEAT_ONE -> MPRepeatType.MPRepeatTypeOne
        REPEAT_ALL -> MPRepeatType.MPRepeatTypeAll
        else -> MPRepeatType.MPRepeatTypeOff
    }

    private fun remoteCommands() {
        val c = MPRemoteCommandCenter.sharedCommandCenter()
        fun ok(block: () -> Unit): (MPRemoteCommandEvent?) -> Long = {
            if (Together.isGuest) MPRemoteCommandHandlerStatusCommandFailed else {
                block()
                MPRemoteCommandHandlerStatusSuccess
            }
        }
        c.playCommand.addTargetWithHandler(ok { play() })
        c.pauseCommand.addTargetWithHandler(ok { pause() })
        c.togglePlayPauseCommand.addTargetWithHandler(ok { if (wantPlay) pause() else play() })
        c.nextTrackCommand.addTargetWithHandler(ok { next() })
        c.previousTrackCommand.addTargetWithHandler(ok { previous() })
        c.changeRepeatModeCommand.currentRepeatType = systemRepeat(repeatMode)
        c.changeRepeatModeCommand.enabled = true
        c.changeRepeatModeCommand.addTargetWithHandler { e: MPRemoteCommandEvent? ->
            val event = e as? MPChangeRepeatModeCommandEvent
            if (event == null || Together.isGuest) MPRemoteCommandHandlerStatusCommandFailed else {
                repeatMode = when (event.repeatType) {
                    MPRepeatType.MPRepeatTypeOne -> REPEAT_ONE
                    MPRepeatType.MPRepeatTypeAll -> REPEAT_ALL
                    else -> REPEAT_OFF
                }
                MPRemoteCommandHandlerStatusSuccess
            }
        }
        c.changePlaybackPositionCommand.addTargetWithHandler { e: MPRemoteCommandEvent? ->
            val ev = e as? MPChangePlaybackPositionCommandEvent
            if (ev == null || !ev.positionTime.isFinite() || durationMs <= 0 || Together.isGuest) {
                MPRemoteCommandHandlerStatusCommandFailed
            } else {
                seekTo((ev.positionTime * 1000).toLong().coerceIn(0L, durationMs))
                MPRemoteCommandHandlerStatusSuccess
            }
        }
    }

    private fun updateNowPlaying() {
        val t = tracks.getOrNull(cur)
        val center = MPNowPlayingInfoCenter.defaultCenter()
        val duration = if (t != null) durationMs else 0L
        MPRemoteCommandCenter.sharedCommandCenter().changePlaybackPositionCommand.enabled = duration > 0 && !Together.isGuest
        if (t == null) {
            center.nowPlayingInfo = null
            return
        }
        if (artUrn != t.urn) {
            artUrn = t.urn
            artwork = null
            loadArtwork(t)
        }
        val info = HashMap<Any?, Any?>()
        info[MPMediaItemPropertyTitle] = t.displayTitle
        info[MPMediaItemPropertyArtist] = t.displayArtist
        if (duration > 0L) info[MPMediaItemPropertyPlaybackDuration] = duration / 1000.0
        info[MPNowPlayingInfoPropertyElapsedPlaybackTime] = positionMs / 1000.0
        info[MPNowPlayingInfoPropertyPlaybackRate] = if (isPlaying) av.rate.toDouble() else 0.0
        artwork?.let { info[MPMediaItemPropertyArtwork] = it }
        center.nowPlayingInfo = info
    }

    private fun loadArtwork(t: Track) {
        val urn = t.urn
        val model = t.artModel() as? String ?: return
        scope.launch {
            val bytes = withContext(IoDispatcher) {
                runCatching {
                    if (model.startsWith("file://")) {
                        Fs.readAtomic(model.removePrefix("file://"))
                    } else {
                        val (n, v) = Api.imageProxyTarget(model)
                        val res = Http.execute(HttpRequest("${Api.IMAGES_BASE}/?t=${formEncode(v)}", headers = listOf(n to v)))
                        res.body.takeIf { res.isSuccessful && it.isNotEmpty() }
                    }
                }.getOrNull()
            } ?: return@launch
            if (artUrn != urn) return@launch
            val image = UIImage.imageWithData(bytes.toNSData()) ?: return@launch
            artwork = MPMediaItemArtwork(boundsSize = image.size, requestHandler = { _ -> image })
            updateNowPlaying()
        }
    }
}
