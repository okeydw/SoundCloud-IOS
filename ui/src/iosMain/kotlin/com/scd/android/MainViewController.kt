package com.scd.android

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.ComposeUIViewController
import coil3.SingletonImageLoader
import com.scd.android.res.Res
import com.scd.android.res.allStringResources
import com.scd.android.res.qr_use_scanner
import com.scd.android.res.star_partner_applied
import com.scd.android.res.star_partner_link_staged
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import platform.Foundation.NSCachesDirectory
import platform.Foundation.NSSearchPathForDirectoriesInDomains
import platform.Foundation.NSUserDomainMask
import platform.UIKit.*

private object IosToast {
    var text by mutableStateOf<String?>(null)
    var serial by mutableIntStateOf(0)
}

private val player: IosPlayer by lazy { IosPlayer() }

private var runtimeInstalled = false

suspend fun runCarAutomation(): Boolean = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) {
    IosCore.start()
    ensureRuntime()
    IosCar.runAutomation(player)
}

fun MainViewController(): UIViewController {
    IosCore.start()
    installUi()
    val vc = ComposeUIViewController { IosRoot() }
    IosFiles.root = vc
    IosGestures.install(vc)
    return vc
}

private fun ensureRuntime() {
    if (runtimeInstalled) return
    runtimeInstalled = true
    Strings.lookup = { name -> Res.allStringResources[name]?.let { text(it) } ?: name }
    Toasts.show = { msg ->
        platform.darwin.dispatch_async(platform.darwin.dispatch_get_main_queue()) {
            IosToast.text = msg
            IosToast.serial++
        }
    }
    PresencePublisher.current = {
        player.currentTrack?.let { t -> PresenceTrack(t.urn, t.displayTitle, t.displayArtist,
            t.permalink_url, player.isPlaying, player.positionMs, player.durationMs, VideoCovers.displayUrl(t)) }
    }
    PlayerHub.player = player
    player.restoreResumption()
    Together.attachPlayer(player)
    Together.notify = { Toasts.show(it) }
    PlatformHooks.toast = { Toasts.show(it) }
    IosCar.start(player)
    IosWidgetBridge.start()
    LocalAudio.importFile = { path, name ->
        try {
            Downloads.importLocal(path, name)
        } finally {
            Fs.delete(path)
        }
    }
    LocalAudio.updateTrack = { urn, title, artist, art ->
        Downloads.updateTrackMetadata(urn, title, artist, art)
    }
    LocalAudio.pickAudio = { cb -> IosFiles.pickAudioFile(cb) }
    LocalAudio.pickImage = { cb ->
        IosImages.pick(
            onPicked = { bytes ->
                cb(bytes)
                true
            },
            onError = { Toasts.show(Strings.get("local_audio_failed")) },
        )
    }
}

private fun installUi() {
    val caches = NSSearchPathForDirectoriesInDomains(NSCachesDirectory, NSUserDomainMask, true).firstOrNull() as? String
    SingletonImageLoader.setSafe { buildScImageLoader(it, caches?.let { c -> "$c/images" }) }
    Toasts.share = IosFiles::shareItem
    Haptics.impl = { level ->
        val style = if (level == 0) UIImpactFeedbackStyle.UIImpactFeedbackStyleLight else UIImpactFeedbackStyle.UIImpactFeedbackStyleMedium
        UIImpactFeedbackGenerator(style = style).impactOccurred()
    }
    IosChrome.darkBars = { dark ->
        UIApplication.sharedApplication.setStatusBarStyle(if (dark) UIStatusBarStyleLightContent else UIStatusBarStyleDarkContent, animated = true)
    }
    ThemeFonts.init()
    ensureRuntime()
}

@Composable
private fun IosRoot() {
    CompositionLocalProvider(LocalQrCamera provides IosQrCamera) {
        Box(Modifier.fillMaxSize()) {
            androidx.compose.runtime.key(Prefs.language) { FullApp(player) }
            ToastHost(Modifier.align(Alignment.BottomCenter))
        }
    }
}

@Composable
private fun ToastHost(modifier: Modifier) {
    val msg = IosToast.text
    val serial = IosToast.serial
    LaunchedEffect(serial) {
        if (msg == null) return@LaunchedEffect
        delay(2_600)
        IosToast.text = null
    }
    AnimatedVisibility(msg != null, modifier = modifier, enter = fadeIn(), exit = fadeOut()) {
        Box(
            Modifier
                .windowInsetsPadding(WindowInsets.navigationBars)
                .padding(start = 24.dp, end = 24.dp, bottom = 96.dp)
                .clip(RoundedCornerShape(18.dp))
                .background(Color(0xE6202024))
                .padding(horizontal = 16.dp, vertical = 10.dp),
        ) {
            Text(msg ?: "", color = Color.White, fontSize = 14.sp, textAlign = TextAlign.Center)
        }
    }
}

object IosLinks {
    fun openLocalAudio(path: String, name: String) {
        AppScope.scope.launch {
            val track = try {
                Downloads.importLocal(path, name)
            } finally {
                Fs.delete(path)
            }
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) {
                if (track != null) NavEvents.openLocalTrack(track)
                else Toasts.show(Strings.get("local_audio_failed"))
            }
        }
    }

    fun open(url: String) {
        if (url.startsWith("scd://widget/")) {
            IosWidgetBridge.command(url.substringAfter("scd://widget/").substringBefore('?').substringBefore('#'))
            return
        }
        if (url.startsWith("sc://", ignoreCase = true)) {
            val partnerRef = PartnerRefFlow.offerIncomingUrl(url)
            if (partnerRef != null) {
                if (Api.sessionId.isNullOrBlank() || Prefs.offline) {
                    showToast(PlatformContext.INSTANCE, text(Res.string.star_partner_link_staged, partnerRef.slug))
                } else {
                    AppScope.scope.launch {
                        runCatching { PartnerRefFlow.flushPending() }
                            .onSuccess { view ->
                                if (view?.status == "attached") {
                                    showToast(PlatformContext.INSTANCE, text(Res.string.star_partner_applied))
                                }
                            }
                            .onFailure { Logs.add("star", "partner ref failed: ${it::class.simpleName}") }
                    }
                }
                return
            }
            if (MobileAccessFlow.offerIncomingUrl(url)) {
                val id = MobileAccessFlow.pendingId
                val cb = MobileAuthParser.parse(url)
                if (id != null && cb != null) {
                    AppScope.scope.launch {
                        runCatching { MobileAccessFlow.submit(id, cb) }
                            .onFailure { Logs.add("auth", "mobile callback failed: ${it::class.simpleName}") }
                    }
                }
            }
            return
        }
        if (SpotifyPkce.isCallback(url)) {
            AppScope.scope.launch {
                runCatching { SpotifyPkce.complete(url) }
                    .onFailure { Logs.add("import", "Spotify sign-in failed: "+it::class.simpleName) }
            }
            return
        }
        if (url.startsWith("scd:")) {
            val parsed = QrLink.parse(url)
            when {
                parsed == null -> Logs.add("qr", "external scd link ignored: malformed")
                parsed.second -> {
                    Logs.add("qr", "external pull link ignored: scan it with the in-app scanner")
                    showToast(PlatformContext.INSTANCE, text(Res.string.qr_use_scanner))
                }
                else -> PendingLink.set(parsed.first, pull = false)
            }
            return
        }
        val host = url.substringAfter("://", "").substringBefore('/').substringBefore('?').lowercase()
        if (host != "soundcloud.com" && !host.endsWith(".soundcloud.com")) return
        val path = "/" + url.substringAfter("://").substringAfter('/', "")
        if (isAuthPage(host, path)) {
            openInBrowser(PlatformContext.INSTANCE, url)
        } else {
            NavEvents.openUrl(url)
        }
    }
}
