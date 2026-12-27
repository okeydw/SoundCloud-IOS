package com.scd.android

import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.UIKitView
import androidx.compose.ui.viewinterop.UIKitInteropProperties
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import platform.AVFoundation.*
import platform.CoreGraphics.CGRectMake
import platform.CoreMedia.*
import platform.Foundation.NSURL
import platform.QuartzCore.CATransaction
import platform.UIKit.UIView
import kotlin.math.abs

@OptIn(ExperimentalForeignApi::class)
private class VideoHost(val surface: AVPlayerLayer) : UIView(frame = CGRectMake(0.0, 0.0, 0.0, 0.0)) {
    init {
        userInteractionEnabled = false
        clipsToBounds = true
        surface.videoGravity = AVLayerVideoGravityResizeAspectFill
        layer.addSublayer(surface)
    }
    override fun layoutSubviews() {
        super.layoutSubviews()
        CATransaction.begin()
        CATransaction.setDisableActions(true)
        surface.frame = bounds
        CATransaction.commit()
    }
}

@OptIn(ExperimentalForeignApi::class, androidx.compose.ui.ExperimentalComposeUiApi::class)
@Composable
internal actual fun SilentVideo(stream: CoverStream, modifier: Modifier, urn: String, held: Boolean, onFirstFrame: () -> Unit, failed: () -> Unit) {
    val player = remember(stream) { AVPlayer().apply { muted = true; allowsExternalPlayback = false; preventsDisplaySleepDuringVideoPlayback = false } }
    val surface = remember(player) { AVPlayerLayer.playerLayerWithPlayer(player) }
    val view = remember(surface) { VideoHost(surface).apply { alpha = 0.0 } }
    var showFrame by remember(player) { mutableStateOf(false) }
    val notifyFrame by rememberUpdatedState(onFirstFrame)
    val onFail by rememberUpdatedState(failed)
    val rangeAsset = remember(stream) {
        if (stream.agent != null && stream.length > 0) VideoRangeAsset(stream) else null
    }
    DisposableEffect(player) {
        onDispose { player.pause(); player.replaceCurrentItemWithPlayerItem(null); surface.player = null; rangeAsset?.close() }
    }
    val active by rememberUpdatedState(!held && NowPlaying.urn == urn)
    LaunchedEffect(player, active) { if (!active) player.pause() }
    LaunchedEffect(player) {
        val url = NSURL.URLWithString(stream.url)
        if (url == null) { onFail(); return@LaunchedEffect }
        val options = stream.agent?.let { mapOf<Any?,Any?>(AVURLAssetHTTPUserAgentKey to it) }
        val item = AVPlayerItem.playerItemWithAsset(rangeAsset?.asset ?: AVURLAsset.URLAssetWithURL(url, options))
        player.replaceCurrentItemWithPlayerItem(item)
        var requested = false
        while (true) {
            if (item.status == AVPlayerItemStatusFailed || player.status == AVPlayerStatusFailed) { onFail(); return@LaunchedEffect }
            val duration = CMTimeGetSeconds(item.duration)
            val time = CMTimeGetSeconds(player.currentTime())
            val target = ((if (active) NowPlaying.position else 0L) + stream.offsetMs) / 1000.0
            val visible = stream.loop || target >= 0 && (!duration.isFinite() || target < duration)
            val play = active && visible && NowPlaying.isPlaying
            val rate = if (stream.loop) 1f else SpeedPitch.clampRate(Prefs.playbackRate)
            if (stream.loop && duration.isFinite() && duration > 0 && time >= duration - 0.05 && play) {
                player.seekToTime(CMTimeMakeWithSeconds(0.0, 1000))
                requested = false
            } else if ((active || !surface.readyForDisplay) && !stream.loop && visible && item.status == AVPlayerItemStatusReadyToPlay && abs(target - time) > 0.95) {
                player.seekToTime(CMTimeMakeWithSeconds(target, 1000))
            }
            if (play && (!requested || player.rate != rate) && item.status == AVPlayerItemStatusReadyToPlay) player.playImmediatelyAtRate(rate)
            if (!play && requested) player.pause()
            requested = play
            if (!showFrame && surface.readyForDisplay) {
                showFrame = true
                notifyFrame()
            }
            if (showFrame && (!active || !NowPlaying.isPlaying)) {
                snapshotFlow { active && NowPlaying.isPlaying }.first { it }
            } else {
                delay(if (surface.readyForDisplay) 120 else 32)
            }
        }
    }
    UIKitView(factory = { view }, update = { it.alpha = if (showFrame) 1.0 else 0.0 }, modifier = modifier,
        properties = UIKitInteropProperties(interactionMode = null))
}

internal actual suspend fun savedPicture(urn: String) = YouTubePictures.saved(urn)
internal actual suspend fun savePicture(track: Track) = YouTubePictures.save(track)
internal actual suspend fun youtubeStreams(urn: String) = YouTubePictures.formats(urn).flatMap {
    val direct = CoverStream(it.url, it.userAgent)
    if (it.length > 0) listOf(direct.copy(length = it.length), direct) else listOf(direct)
}

internal actual suspend fun savedCovers(urn: String) = OfflineCoverVideos.saved(urn)
internal actual suspend fun saveCoverVideo(track: Track, candidates: List<TrackVideo>) = OfflineCoverVideos.save(track, candidates)
