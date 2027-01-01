package com.scd.android

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

object NowPlaying {
    var urn by mutableStateOf<String?>(null)
    internal var track by mutableStateOf<Track?>(null)
    val title: String get() = track?.displayTitle.orEmpty()
    val trackLink: String? get() = track?.permalink_url
    var artist by mutableStateOf("")
    var artistUrn by mutableStateOf<String?>(null)
    var artworkUri by mutableStateOf<String?>(null)
    var waveformUrl by mutableStateOf<String?>(null)
    var genre by mutableStateOf<String?>(null)
    var isPlaying by mutableStateOf(false)
    var shuffle by mutableStateOf(false)
    var repeatMode by mutableStateOf(REPEAT_OFF)
    var position by mutableLongStateOf(0L)
    var duration by mutableLongStateOf(0L)
    var openPlayerRequest by mutableStateOf(false)
    var openQueueRequest by mutableStateOf(false)
    var openWaveRequest by mutableStateOf(false)
    var finePosition by mutableStateOf(false)
    var autoContinue by mutableStateOf(false)
    var source by mutableStateOf<String?>(null)
    var queueRevision by mutableIntStateOf(0)
}

fun NowPlaying.sync(q: QueuePlayer) {
    val t = q.currentTrack
    androidx.compose.runtime.snapshots.Snapshot.withMutableSnapshot {
        urn = q.currentUrn
        track = t
        artist = t?.displayArtist.orEmpty()
        artistUrn = t?.user?.urn
        artworkUri = t?.artModel() as? String
        waveformUrl = t?.waveform_url
        genre = t?.genre
        isPlaying = q.isPlaying
        shuffle = ShuffleQueue.active(q)
        repeatMode = q.repeatMode
        queueRevision++
    }
    WaveState.remember(urn, q.positionMs)
    WaveCache.prefetch(urn, waveformUrl)
    if (q.nextIndex in 0 until q.itemCount) {
        q.trackAt(q.nextIndex)?.let { WaveCache.prefetch(it.urn, it.waveform_url) }
    }
}
