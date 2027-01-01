package com.scd.android

import androidx.compose.animation.core.animate
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.Dp
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.*
import androidx.compose.ui.unit.dp
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.graphicsLayer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.sign

class TrackSwipeFade(private val scope: CoroutineScope) {
    var window by mutableStateOf<QueuePreview?>(null)
        private set
    var distance by mutableFloatStateOf(0f)
        private set
    private var threshold = 1f
    private var travel = 1f
    private var distanceLimit = 1f
    private var animation: Job? = null
    private var settling = false

    val fraction: Float get() = (abs(distance) / travel).coerceIn(0f, 1f)
    val target: Track? get() = if (distance < 0f) window?.next else window?.previous

    fun begin(preview: QueuePreview, thresholdPx: Float, travelPx: Float = thresholdPx, limitPx: Float = Float.MAX_VALUE) {
        reset()
        if (Together.isGuest) return
        window = preview
        threshold = thresholdPx.coerceAtLeast(1f)
        travel = travelPx.coerceAtLeast(threshold)
        distanceLimit = limitPx.coerceAtLeast(travel)
    }

    fun drag(dx: Float) {
        if (settling) return
        distance = (distance + dx).coerceIn(if (window?.next != null) -distanceLimit else 0f,
            if (window?.previous != null) distanceLimit else 0f)
    }

    fun cancel() {
        animation?.cancel()
        settling = true
        animation = scope.launch {
            animate(distance, 0f, animationSpec = tween(380, easing = CubicBezierEasing(0.16f, 1f, 0.3f, 1f))) { value, _ -> distance = value }
            reset()
        }
    }

    fun finish(controller: QueuePlayer?) {
        if (Together.isGuest) { reset(); return }
        if (settling) return
        val snapshot = window ?: return
        val next = distance < 0f
        val targetIndex = if (next) snapshot.nextIndex else snapshot.previousIndex
        val targetId = if (next) snapshot.nextId else snapshot.previousId
        fun stillValid(): Boolean {
            val player = controller ?: return false
            val actualIndex = if (next) player.nextIndex else player.previousIndex
            return player.currentUrn == snapshot.currentId && player.currentIndex == snapshot.currentIndex &&
                actualIndex == targetIndex && targetIndex in 0 until player.itemCount &&
                player.urnAt(targetIndex) == targetId
        }
        if (abs(distance) < threshold || controller == null || target == null || !stillValid()) {
            cancel()
            return
        }
        settling = true
        animation?.cancel()
        animation = scope.launch {
            animate(distance, sign(distance) * travel, animationSpec = tween(240, easing = CubicBezierEasing(0.16f, 1f, 0.3f, 1f))) { value, _ -> distance = value }
            if (!stillValid()) {
                reset()
                return@launch
            }
            controller.seekTo(targetIndex, 0L)
            delay(600)
            reset()
        }
    }

    fun reset() {
        animation?.cancel()
        animation = null
        settling = false
        distance = 0f
        window = null
    }
}

@Composable
fun SlidingTrack(
    state: TrackSwipeFade,
    current: Track?,
    modifier: Modifier = Modifier,
    tilt: Boolean = false,
    content: @Composable (Track) -> Unit,
) {
    val from = currentTrackMetadata(state, current)
    val to = state.target
    val progress = if (to == null) 0f else state.fraction
    val direction = sign(state.distance)
    Box(modifier.clipToBounds()) {
        Box(Modifier.fillMaxWidth().graphicsLayer {
            translationX = direction * progress * (size.width + 24.dp.toPx())
            if (tilt) rotationZ = direction * progress * 6f
        }) { content(from) }
        if (to != null && progress > 0f) {
            Box(Modifier.matchParentSize().graphicsLayer {
                translationX = direction * (progress - 1f) * (size.width + 24.dp.toPx())
                if (tilt) rotationZ = direction * (progress - 1f) * 6f
            }) { content(to) }
        }
    }
}

@Composable
fun rememberTrackSwipeFade(preview: QueuePreview): TrackSwipeFade {
    val scope = rememberCoroutineScope()
    val state = remember(scope) { TrackSwipeFade(scope) }
    LaunchedEffect(preview.currentId, preview.currentIndex) {
        state.window?.let {
            if (it.currentId != preview.currentId || it.currentIndex != preview.currentIndex) state.reset()
        }
    }
    return state
}

@Composable
fun FadingTrack(
    state: TrackSwipeFade,
    current: Track?,
    modifier: Modifier = Modifier,
    content: @Composable (Track) -> Unit,
) {
    val from = currentTrackMetadata(state, current)
    val forward by remember(state) { derivedStateOf { state.distance < 0f } }
    val to = if (forward) state.window?.next else state.window?.previous
    val showTarget by remember(state) {
        derivedStateOf {
            val target = if (state.distance < 0f) state.window?.next else state.window?.previous
            target != null && state.fraction > 0f
        }
    }
    Box(modifier) {
        Box(Modifier.fillMaxWidth().graphicsLayer {
            val hasTarget = (if (state.distance < 0f) state.window?.next else state.window?.previous) != null
            alpha = if (hasTarget) 1f - state.fraction else 1f
        }) { content(from) }
        if (to != null && showTarget) {
            Box(Modifier.matchParentSize().graphicsLayer { alpha = state.fraction }) { content(to) }
        }
    }
}

private fun currentTrackMetadata(state: TrackSwipeFade, current: Track?): Track =
    state.window?.current ?: current ?: Track(
        urn = NowPlaying.urn.orEmpty(), title = NowPlaying.title,
        user = TrackUser(username = NowPlaying.artist), artwork_url = NowPlaying.artworkUri,
    )

internal enum class CoverContent {
    Loading, Frame, Artwork;

    val showPoster: Boolean get() = this != Frame
}

private data class CoverPage(val urn: String, val metadata: Track)

@Composable
internal fun TrackCoverPager(
    swipe: TrackSwipeFade,
    preview: QueuePreview,
    modifier: Modifier,
    currentTrack: Track? = null,
    corner: Dp = 0.dp,
    tilt: Boolean = false,
    fade: Boolean = false,
    zoom: Int? = null,
    playVideo: Boolean = true,
    artwork: @Composable (Track) -> Unit,
) {
    val queue = swipe.window ?: preview
    val current = CoverPage(queue.currentId ?: NowPlaying.urn.orEmpty(), currentTrackMetadata(swipe, queue.current))
    val forward by remember(swipe) { derivedStateOf { swipe.distance <= 0f } }
    val dragging by remember(swipe) { derivedStateOf { swipe.distance != 0f } }
    val neighborId = if (forward) queue.nextId else queue.previousId
    val neighborMetadata = if (forward) queue.next else queue.previous
    val video = TrackClipControl.isEnabled(current.urn) && playVideo
    val neighbor = if (neighborId != null && neighborId != current.urn && neighborMetadata != null &&
        (dragging || (!fade && video && NowPlaying.isPlaying))) CoverPage(neighborId, neighborMetadata) else null
    val states = remember { mutableStateMapOf<String, CoverContent>() }
    fun content(page: CoverPage, allowVideo: Boolean) = if (allowVideo) states[page.urn] ?: CoverContent.Loading else CoverContent.Artwork
    val pages = listOfNotNull(current, neighbor)
    Box(modifier.clipToBounds()) {
        for (page in pages) key(page.urn) {
            val isNeighbor = page.urn == neighbor?.urn
            val allowVideo = video && page.urn.isNotBlank() && (!fade || (!isNeighbor && !dragging))
            Box(Modifier.matchParentSize().graphicsLayer {
                val curFraction = if (neighbor == null) 0f else swipe.fraction
                val curDirection = sign(swipe.distance)
                val offset = when {
                    isNeighbor -> curDirection * (curFraction - 1f)
                    page == current -> curDirection * curFraction
                    else -> 0f
                }
                alpha = when {
                    isNeighbor && !dragging -> 0f
                    fade && isNeighbor -> curFraction
                    fade && page == current -> 1f - curFraction
                    else -> 1f
                }
                translationX = when {
                    isNeighbor && !dragging -> size.width + 24.dp.toPx()
                    fade -> 0f
                    else -> offset * (size.width + 24.dp.toPx())
                }
                if (tilt) rotationZ = offset * 6f
            }.clip(RoundedCornerShape(corner))) {
                if (allowVideo) {
                    val track = currentTrack?.takeIf { it.urn == page.urn } ?: page.metadata
                    val layer = Modifier.matchParentSize()
                    VideoArtwork(track, if (zoom == null) layer else layer.immersiveZoom(zoom), held = false) {
                        states[page.urn] = it
                    }
                    DisposableEffect(page.urn) { onDispose { states.remove(page.urn) } }
                }
                if (content(page, allowVideo).showPoster) Box(Modifier.matchParentSize()) {
                    artwork(page.metadata)
                }
            }
        }
    }
}
