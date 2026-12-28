package com.scd.android

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.ProvidableCompositionLocal
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.addOutline
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.Dp
import coil3.SingletonImageLoader
import coil3.compose.LocalPlatformContext
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.toBitmap
import com.scd.android.res.Res
import com.scd.android.res.ic_music
import com.scd.android.res.background_failed
import com.scd.android.res.cover_saved
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.skia.FilterBlurMode
import org.jetbrains.skia.MaskFilter
import platform.AVFAudio.AVAudioSession
import platform.AVFAudio.AVAudioSessionRecordPermissionGranted
import platform.Foundation.NSCalendar
import platform.Foundation.NSCalendarUnitHour
import platform.Foundation.NSDate
import platform.darwin.dispatch_async
import platform.darwin.dispatch_get_main_queue

actual val LocalAppContext: ProvidableCompositionLocal<PlatformContext> = staticCompositionLocalOf { PlatformContext.INSTANCE }

@Composable
actual fun PlatformBackHandler(enabled: Boolean, onBack: () -> Unit) = IosBackHandler(enabled, onBack)

@Composable
actual fun KeepPlayerAwake() {
    androidx.compose.runtime.DisposableEffect(Unit) {
        val app = platform.UIKit.UIApplication.sharedApplication
        app.setIdleTimerDisabled(true)
        onDispose { app.setIdleTimerDisabled(false) }
    }
}

@Composable
actual fun SystemBars(dark: Boolean) {
    LaunchedEffect(dark) { IosChrome.darkBars(dark) }
}

@Composable
actual fun platformPainter(icon: Any): Painter = painterResource(Res.drawable.ic_music)

private val artColorLock = Any()
private val artColorCache = LinkedHashMap<Any, Color>()

private fun getArtColorCached(model: Any): Color? = locked(artColorLock) {
    val existing = artColorCache.remove(model) ?: return@locked null
    artColorCache[model] = existing
    existing
}

private fun putArtColorCached(model: Any, color: Color) {
    locked(artColorLock) {
        artColorCache.remove(model)
        artColorCache[model] = color
        while (artColorCache.size > 64) {
            val oldest = artColorCache.keys.firstOrNull() ?: break
            artColorCache.remove(oldest)
        }
    }
}

@Composable
actual fun rememberArtColor(model: Any?): Color? {
    val context = LocalPlatformContext.current
    var color by remember(model) {
        mutableStateOf<Color?>(if (model == null) null else getArtColorCached(model))
    }
    LaunchedEffect(model, context) {
        if (model == null) {
            color = null
            return@LaunchedEffect
        }
        getArtColorCached(model)?.let {
            color = it
            return@LaunchedEffect
        }
        color = runCatching {
            val request = ImageRequest.Builder(context).data(model).size(48).build()
            val image = (SingletonImageLoader.get(context).execute(request) as? SuccessResult)?.image ?: return@runCatching null
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
                val bmp = image.toBitmap()
                var best = 0
                var bestScore = -1f
                for (y in 0 until bmp.height step 4) for (x in 0 until bmp.width step 4) {
                    val c = bmp.getColor(x, y)
                    val r = (c shr 16 and 0xFF) / 255f
                    val g = (c shr 8 and 0xFF) / 255f
                    val b = (c and 0xFF) / 255f
                    val max = maxOf(r, g, b)
                    val min = minOf(r, g, b)
                    val score = (max - min) * (0.4f + max)
                    if (score > bestScore) {
                        bestScore = score
                        best = c
                    }
                }
                Color(best or (0xFF shl 24))
            }
        }.onFailure { if (it is kotlinx.coroutines.CancellationException) throw it }.getOrNull()?.also {
            putArtColorCached(model, it)
        }
    }
    val tint by animateColorAsState(
        targetValue = color ?: LocalGlass.current.accent,
        animationSpec = tween(650, easing = FastOutSlowInEasing),
        label = "artwork tint",
    )
    return tint
}

actual fun Modifier.softShadow(shape: Shape, radius: Dp, color: Color, offsetY: Dp): Modifier =
    if (radius <= Dp(0f) || color.alpha <= 0.001f) this else drawWithCache {
        val outline = shape.createOutline(size, layoutDirection, this)
        val path = Path().apply { addOutline(outline) }
        val paint = Paint().apply {
            this.color = color
            asFrameworkPaint().maskFilter = MaskFilter.makeBlur(FilterBlurMode.NORMAL, radius.toPx() / 2f)
        }
        val dy = offsetY.toPx()
        onDrawBehind {
            clipPath(path, androidx.compose.ui.graphics.ClipOp.Difference) {
                drawIntoCanvas { canvas ->
                    canvas.save()
                    canvas.translate(0f, dy)
                    canvas.drawPath(path, paint)
                    canvas.restore()
                }
            }
        }
    }

actual fun currentHour(): Int = NSCalendar.currentCalendar.component(NSCalendarUnitHour, NSDate()).toInt()

actual fun isLowRamDevice(context: PlatformContext): Boolean = false

actual fun openLink(context: PlatformContext, url: String) = openInBrowser(context, url)

actual fun hasMicPermission(context: PlatformContext): Boolean =
    AVAudioSession.sharedInstance().recordPermission == AVAudioSessionRecordPermissionGranted

@Composable
actual fun rememberMicPermissionRequest(onResult: (Boolean) -> Unit): () -> Unit {
    val latest by androidx.compose.runtime.rememberUpdatedState(onResult)
    return remember {
        {
            AVAudioSession.sharedInstance().requestRecordPermission { granted ->
                dispatch_async(dispatch_get_main_queue()) { latest(granted) }
            }
        }
    }
}

@OptIn(kotlin.io.encoding.ExperimentalEncodingApi::class)
@Composable
actual fun rememberImageBase64Picker(onPicked: (String) -> Unit): () -> Unit {
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val latest by androidx.compose.runtime.rememberUpdatedState(onPicked)
    return remember {
        {
            scope.launch {
                IosImages.pick(
                    onPicked = { bytes ->
                        if (bytes.isNotEmpty() && bytes.size <= 4_000_000) {
                            latest(kotlin.io.encoding.Base64.encode(bytes))
                            true
                        } else {
                            false
                        }
                    },
                    onError = {},
                )
            }
        }
    }
}

@Composable
actual fun rememberCoverPicker(urn: String): () -> Unit {
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val failed = org.jetbrains.compose.resources.stringResource(com.scd.android.res.Res.string.background_failed)
    val saved = org.jetbrains.compose.resources.stringResource(com.scd.android.res.Res.string.cover_saved)
    return {
        scope.launch {
            androidx.compose.runtime.withFrameNanos { }
            IosImages.pick(
                onPicked = { bytes -> PlaylistCovers.setBytes(urn, bytes).also { if (it) Toasts.show(saved) } },
                onError = { Toasts.show(failed) },
            )
        }
    }
}

object IosChrome {
    var darkBars: (Boolean) -> Unit = {}
}

@OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
actual fun fullscreenDialogProperties(): androidx.compose.ui.window.DialogProperties =
    androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false, usePlatformInsets = false)
