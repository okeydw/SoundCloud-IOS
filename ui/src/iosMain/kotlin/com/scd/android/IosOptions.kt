package com.scd.android

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.scd.android.res.*
import kotlinx.coroutines.launch
import kotlin.math.roundToInt
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.*
import org.jetbrains.compose.resources.stringResource
import platform.Foundation.*
import platform.UIKit.*

@Composable
internal fun IosClipsCacheControl() {
    val scope = rememberCoroutineScope()
    var clipBytes by remember { mutableLongStateOf(0L) }
    var confirm by remember { mutableStateOf(false) }
    val deletedText = stringResource(Res.string.settings_clips_deleted)
    LaunchedEffect(Unit) {
        clipBytes = withContext(IoDispatcher) { StreamFiles.clipsSizeBytes() }
    }
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Column(Modifier.weight(1f).padding(end = 12.dp)) {
            Text(stringResource(Res.string.settings_delete_clips), style = GlassType.rowTitle, color = LocalGlass.current.text)
            Text(
                stringResource(Res.string.settings_delete_clips_sub, sizeLabel(clipBytes)),
                style = GlassType.small,
                color = LocalGlass.current.text2,
            )
        }
        OutlinedButton(
            enabled = clipBytes > 0L,
            onClick = { confirm = true },
        ) {
            Text(stringResource(Res.string.delete))
        }
    }
    if (confirm) {
        AlertDialog(
            onDismissRequest = { confirm = false },
            title = { Text(stringResource(Res.string.settings_delete_clips)) },
            text = { Text(stringResource(Res.string.settings_delete_clips_confirm)) },
            confirmButton = {
                TextButton(onClick = {
                    confirm = false
                    scope.launch {
                        withContext(IoDispatcher) { StreamFiles.clearClips() }
                        clipBytes = 0L
                        Toasts.show(deletedText)
                    }
                }) { Text(stringResource(Res.string.delete)) }
            },
            dismissButton = {
                TextButton(onClick = { confirm = false }) { Text(stringResource(Res.string.cancel)) }
            },
        )
    }
}

@Composable
internal fun PlaybackOptions() {
    Toggle(stringResource(Res.string.crossfade), stringResource(Res.string.crossfade_hint), Prefs.crossfade, Prefs::changeCrossfade)
    if (Prefs.crossfade) {
        Label(stringResource(Res.string.fade_curve))
        Box(Modifier.padding(horizontal = 12.dp)) {
            SettingsFadeCurves(listOf("power" to stringResource(Res.string.fade_power),
                "linear" to stringResource(Res.string.fade_linear), "smooth" to stringResource(Res.string.fade_smooth)),
                Prefs.crossfadeCurve, Prefs::changeCrossfadeCurve)
        }
        val length = stringResource(Res.string.crossfade_length)
        Row(Modifier.fillMaxWidth().settingsAnchor(length).padding(horizontal = 16.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(length, modifier = Modifier.weight(1f), style = GlassType.rowTitle, color = LocalGlass.current.text)
            Text(stringResource(Res.string.crossfade_seconds, Prefs.crossfadeSeconds),
                style = GlassType.rowTitle, color = LocalGlass.current.accent)
        }
        AppSlider(Prefs.crossfadeSeconds.toFloat(), { Prefs.changeCrossfadeSeconds(it.roundToInt()) },
            Modifier.fillMaxWidth().padding(horizontal = 16.dp), valueRange = 1f..30f, steps = 28)
    }
    Toggle(stringResource(Res.string.normalize_volume), stringResource(Res.string.normalize_volume_hint), Prefs.normalizeVolume, Prefs::changeNormalizeVolume)
    Toggle(stringResource(Res.string.skip_edge_silence), stringResource(Res.string.skip_edge_silence_hint), Prefs.skipEdgeSilence, Prefs::changeSkipEdgeSilence)
}

@Composable
internal fun BlockedArtistsRow() {
    var blocked by remember { mutableStateOf(false) }
    IosRow(Res.drawable.ic_block, stringResource(Res.string.blocked_title),
        stringResource(Res.string.blocked_count, BlockedArtists.entries.size)) { blocked = true }
    if (blocked) BlockedArtistsDialog { blocked = false }
}

@OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)
@Composable
internal fun StorageOptions() {
    val scope = rememberCoroutineScope()
    val imageCache = coil3.SingletonImageLoader.get(coil3.compose.LocalPlatformContext.current)
    val tracks = Downloads.downloaded
    var revision by remember { mutableIntStateOf(0) }
    var sizes by remember { mutableStateOf(Triple(0L, 0L, 0L)) }
    var clipsBytes by remember { mutableLongStateOf(0L) }
    var wipe by remember { mutableStateOf<List<String>?>(null) }
    var confirmClips by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    val clipsDeletedText = stringResource(Res.string.settings_clips_deleted)
    LaunchedEffect(tracks, revision, Prefs.cacheLimit, Prefs.cacheDays) {
        val loaded = withContext(IoDispatcher) {
            StreamFiles.trim()
            val attributes = NSFileManager.defaultManager.attributesOfFileSystemForPath(Dirs.files, null)
            val clips = StreamFiles.clipsSizeBytes()
            val cachedClips = StreamFiles.cachedClipsSizeBytes()
            val cacheOnly = (StreamFiles.cacheSize() + (imageCache.diskCache?.size ?: 0L) - cachedClips).coerceAtLeast(0L)
            Pair(
                Triple(
                    tracks.sumOf { Downloads.localPath(it)?.let(StreamFiles::sizeOf) ?: 0L },
                    cacheOnly,
                    (attributes?.get(NSFileSystemFreeSize) as? NSNumber)?.longLongValue ?: 0L,
                ),
                clips,
            )
        }
        sizes = loaded.first
        clipsBytes = loaded.second
    }
    Panel {
        Column(Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 6.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                StorageStatCard(stringResource(Res.string.storage_downloaded), sizeLabel(sizes.first), Modifier.weight(1f))
                StorageStatCard(stringResource(Res.string.storage_clips), sizeLabel(clipsBytes), Modifier.weight(1f))
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                StorageStatCard(stringResource(Res.string.storage_cache), sizeLabel(sizes.second), Modifier.weight(1f))
                StorageStatCard(stringResource(Res.string.storage_free), sizeLabel(sizes.third), Modifier.weight(1f))
            }
        }
        Box(Modifier.padding(horizontal = 8.dp)) {
            OptionMenu(
                stringResource(Res.string.cache_limit),
                CacheLimits.sizes.associateWith { if (it == 0L) stringResource(Res.string.cache_unlimited) else stringResource(Res.string.cache_gb, (it shr 30).toInt()) },
                Prefs.cacheLimit,
                Prefs::changeCacheLimit,
            )
        }
        Box(Modifier.padding(horizontal = 8.dp)) {
            OptionMenu(
                stringResource(Res.string.cache_keep),
                CacheLimits.days.associateWith { if (it == 0) stringResource(Res.string.cache_forever) else stringResource(Res.string.cache_days, it) },
                Prefs.cacheDays,
                Prefs::changeCacheDays,
            )
        }
        Toggle(stringResource(Res.string.offline_mode), "", Prefs.offline) { Prefs.setOfflineMode(it) }
        Toggle(stringResource(Res.string.offline_auto), stringResource(Res.string.offline_auto_hint), Prefs.autoOffline) { Prefs.changeAutoOffline(it) }
        Toggle(stringResource(Res.string.battery_saver), stringResource(Res.string.battery_saver_hint), Prefs.batterySaver) { Prefs.changeBatterySaver(it) }
        Toggle(stringResource(Res.string.battery_saver_auto), stringResource(Res.string.battery_saver_auto_hint), Prefs.autoBatterySaver) { Prefs.changeAutoBatterySaver(it) }
        Toggle(stringResource(Res.string.auto_cache_likes), "", Prefs.autoCacheLikes) {
            Prefs.changeAutoCacheLikes(it)
            if (it) IosLikesAutoCache.run() else Downloads.cancelList(PlatformContext.INSTANCE, IosLikesAutoCache.KEY)
        }
        Toggle(stringResource(Res.string.prefetch_wifi_only), "", Prefs.prefetchWifiOnly) {
            Prefs.changePrefetchWifiOnly(it)
            if (!it) IosLikesAutoCache.run()
        }
        if (busy) CircularProgressIndicator(Modifier.padding(12.dp)) else {
            Column(Modifier.padding(horizontal = 10.dp, vertical = 6.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                AppSecondaryButton(
                    text = stringResource(Res.string.storage_cache_clear),
                    icon = Res.drawable.ic_clear,
                    modifier = Modifier.fillMaxWidth(),
                    onClick = {
                        scope.launch {
                            busy = true
                            try {
                                imageCache.memoryCache?.clear()
                                withContext(IoDispatcher) { imageCache.diskCache?.clear(); StreamFiles.trim(clear = true) }
                            } finally { revision++; busy = false }
                        }
                    },
                )
                AppAccentButton(
                    text = stringResource(Res.string.download_song_covers),
                    icon = Res.drawable.ic_image,
                    enabled = !Prefs.offline && !LibraryArtwork.running,
                    loading = LibraryArtwork.running,
                    modifier = Modifier.fillMaxWidth(),
                    onClick = LibraryArtwork::start,
                )
                LibraryArtwork.progress?.let { result ->
                    if (LibraryArtwork.running && result.total > 0) LinearProgressIndicator(
                        progress = { result.checked.toFloat() / result.total }, modifier = Modifier.fillMaxWidth())
                    Hint(stringResource(Res.string.song_covers_saved, result.saved, result.total))
                    if (result.likesIncomplete) Hint(stringResource(Res.string.song_covers_partial))
                }
                AppDangerButton(
                    text = stringResource(Res.string.settings_delete_clips),
                    icon = Res.drawable.ic_film,
                    enabled = clipsBytes > 0L,
                    modifier = Modifier.fillMaxWidth(),
                    onClick = { confirmClips = true },
                )
                if (tracks.isNotEmpty()) {
                    AppDangerButton(
                        text = stringResource(Res.string.clear_downloads),
                        icon = Res.drawable.ic_trash,
                        modifier = Modifier.fillMaxWidth(),
                        onClick = { wipe = tracks.toList() },
                    )
                }
            }
        }
    if (confirmClips) {
        AlertDialog(
            onDismissRequest = { confirmClips = false },
            title = { Text(stringResource(Res.string.settings_delete_clips)) },
            text = { Text(stringResource(Res.string.settings_delete_clips_confirm)) },
            confirmButton = {
                TextButton(onClick = {
                    confirmClips = false
                    scope.launch {
                        withContext(IoDispatcher) { StreamFiles.clearClips() }
                        revision++
                        Toasts.show(clipsDeletedText)
                    }
                }) { Text(stringResource(Res.string.delete)) }
            },
            dismissButton = {
                TextButton(onClick = { confirmClips = false }) { Text(stringResource(Res.string.cancel)) }
            },
        )
    }
        StoragePanel()
    }
    wipe?.let { selected ->
        AlertDialog(onDismissRequest = { wipe = null }, text = { Text(stringResource(Res.string.clear_downloads_q, selected.size)) },
            confirmButton = { TextButton(onClick = {
                wipe = null
                scope.launch {
                    busy = true
                    try { Downloads.removeAll(selected) } finally { revision++; busy = false }
                }
            }) { Text(stringResource(Res.string.delete)) } },
            dismissButton = { TextButton(onClick = { wipe = null }) { Text(stringResource(Res.string.cancel)) } })
    }
}

private fun sizeLabel(bytes: Long): String = NSByteCountFormatter.stringFromByteCount(bytes, NSByteCountFormatterCountStyleFile)

@Composable
private fun StorageStatCard(label: String, value: String, modifier: Modifier = Modifier) {
    Column(
        modifier
            .settingsGlass(androidx.compose.foundation.shape.RoundedCornerShape(14.dp))
            .padding(horizontal = 10.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Text(label, style = GlassType.small, color = LocalGlass.current.text2, maxLines = 1)
        Text(value, style = GlassType.rowTitle, color = LocalGlass.current.text, maxLines = 1)
    }
}

@Composable
internal fun <T> OptionMenu(title: String, values: Map<T, String>, selected: T, change: (T) -> Unit) {
    var open by remember { mutableStateOf(false) }
    val keys = remember(values) { values.keys.toList() }
    val options = remember(values) {
        keys.mapIndexed { idx, k -> PickerOption(idx.toString(), values[k].orEmpty()) }
    }
    val selectedIdx = keys.indexOf(selected).coerceAtLeast(0).toString()
    AppDropdownRow(title = title, valueLabel = values[selected].orEmpty()) { open = true }
    if (open) {
        AppPickerDialog(
            title = title,
            options = options,
            selectedId = selectedIdx,
            onDismiss = { open = false },
            onSelect = { id -> id.toIntOrNull()?.let { keys.getOrNull(it) }?.let(change) },
        )
    }
}

@Composable
internal fun AppearanceOptions() {
    val failed = stringResource(Res.string.theme_failed)
    val app = UIApplication.sharedApplication
    var icon by remember { mutableStateOf(app.alternateIconName ?: "AppIcon") }
    if (app.supportsAlternateIcons) {
        Panel {
            Label(stringResource(Res.string.icon_title))
            val scope = rememberCoroutineScope()
            var switching by remember { mutableStateOf(false) }
            val options = remember { listOf(
                Triple("AppIcon", Res.string.theme_font_default, Res.drawable.launcher_appicon),
                Triple("Blue", Res.string.icon_blue, Res.drawable.launcher_blue),
                Triple("Orange", Res.string.icon_orange, Res.drawable.launcher_orange),
                Triple("ember", Res.string.icon_ember, Res.drawable.launcher_ember),
                Triple("mono", Res.string.icon_mono, Res.drawable.launcher_mono),
                Triple("glass", Res.string.icon_glass, Res.drawable.launcher_glass),
                Triple("dusk", Res.string.icon_dusk, Res.drawable.launcher_dusk),
                Triple("wave", Res.string.icon_wave, Res.drawable.launcher_wave),
                Triple("porcelain", Res.string.icon_porcelain, Res.drawable.launcher_porcelain),
                Triple("sakura", Res.string.icon_sakura, Res.drawable.launcher_sakura),
                Triple("vinyl", Res.string.icon_vinyl, Res.drawable.launcher_vinyl),
                Triple("aurora", Res.string.icon_aurora, Res.drawable.launcher_aurora),
                Triple("neon", Res.string.icon_neon, Res.drawable.launcher_neon),
                Triple("moon", Res.string.icon_moon, Res.drawable.launcher_moon),
                Triple("holo", Res.string.icon_holo, Res.drawable.launcher_holo),
                Triple("paper", Res.string.icon_paper, Res.drawable.launcher_paper),
                Triple("pixel", Res.string.icon_pixel, Res.drawable.launcher_pixel),
                Triple("jelly", Res.string.icon_jelly, Res.drawable.launcher_jelly),
                Triple("gold", Res.string.icon_gold, Res.drawable.launcher_gold),
                Triple("phones", Res.string.icon_phones, Res.drawable.launcher_phones),
                Triple("cat", Res.string.icon_cat, Res.drawable.launcher_cat),
                Triple("synthwave", Res.string.icon_synthwave, Res.drawable.launcher_synthwave),
                Triple("cassette", Res.string.icon_cassette, Res.drawable.launcher_cassette),
                Triple("classic", Res.string.icon_classic, Res.drawable.launcher_classic),
                Triple("frost", Res.string.icon_frost, Res.drawable.launcher_frost),
                Triple("polar_night", Res.string.icon_polar_night, Res.drawable.launcher_polar_night),
            ) }
            Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                val selected = options.firstOrNull { it.first == icon } ?: options.first()
                Text(stringResource(selected.second), style = MaterialTheme.typography.labelLarge)
                Spacer(Modifier.height(8.dp))
                AppIconGrid {
                    options.forEach { (name, label, image) ->
                        AppIconTile(org.jetbrains.compose.resources.painterResource(image), stringResource(label), name == icon, !switching) {
                            if (name != icon && !switching) {
                                switching = true
                                app.setAlternateIconName(name.takeUnless { it == "AppIcon" }) { error ->
                                    scope.launch {
                                        switching = false
                                        if (error == null) icon = name else Toasts.show(error.localizedDescription)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun LanguageOptions() {
    val languageNames = mapOf("system" to stringResource(Res.string.theme_system), "en" to "English", "ru" to "Русский",
        "be" to "Беларуская", "de" to "Deutsch", "es" to "Español", "fr" to "Français", "ko" to "한국어", "tr" to "Türkçe", "zh" to "中文")
    Box(Modifier.padding(horizontal = 8.dp)) {
        OptionMenu(stringResource(Res.string.language), languageNames, Prefs.language) { code ->
            val defaults = NSUserDefaults.standardUserDefaults
            if (code == "system") defaults.removeObjectForKey("AppleLanguages")
            else defaults.setObject(listOf(if (code == "zh") "zh-Hans" else code), forKey = "AppleLanguages")
            Prefs.changeLanguage(code)
        }
    }
}

@Composable
internal fun AdvancedOptions() {
    val failed = stringResource(Res.string.theme_failed)
    Panel {
        ColorField(stringResource(Res.string.accent_color), Prefs.accent, AccentPalette.DEFAULT, change = Prefs::changeAccent)
        ColorField(stringResource(Res.string.background_color), Prefs.bgColor1, inherited = MaterialTheme.colorScheme.background.toArgb()) { Prefs.changeBackgroundColors(it, Prefs.bgColor2) }
        ColorField(stringResource(Res.string.text_color), Prefs.textColor, inherited = MaterialTheme.colorScheme.onBackground.toArgb(), change = Prefs::changeTextColor)
        Label(stringResource(Res.string.header_alpha) + "  ${(Prefs.headerAlpha * 100).roundToInt()}%")
        Box(Modifier.padding(horizontal = 12.dp)) {
            AppSlider(Prefs.headerAlpha, Prefs::changeHeaderAlpha)
        }
        Label(stringResource(Res.string.footer_alpha) + "  ${(Prefs.footerAlpha * 100).roundToInt()}%")
        Box(Modifier.padding(horizontal = 12.dp)) {
            AppSlider(Prefs.footerAlpha, Prefs::changeFooterAlpha)
        }
        IosRow(Res.drawable.ic_music, stringResource(Res.string.theme_font), Prefs.themeFontName) {
            IosFiles.pick { bytes, name -> if (!ThemeFonts.save(bytes, name)) Toasts.show(failed) }
        }
        if (Prefs.themeFontPath != null) Choice(stringResource(Res.string.theme_font_default), false) { ThemeFonts.clear() }
        Label(stringResource(Res.string.theme_share))
        IosRow(Res.drawable.ic_import, stringResource(Res.string.theme_import)) {
            IosFiles.pick(documentTypes = listOf("public.json")) { bytes, name -> if (!ThemeFiles.import(bytes, name)) Toasts.show(failed) }
        }
        IosRow(Res.drawable.ic_share, stringResource(Res.string.theme_export)) {
            runCatching { IosFiles.share("SoundCloud-theme.json", ThemeFiles.export()) }.onFailure { Toasts.show(failed) }
        }
    }
}

@Composable
internal fun ColorField(title: String, selected: Int, default: Int = 0, inherited: Int = default, change: (Int) -> Unit) {
    var open by remember { mutableStateOf(false) }
    var sample by remember { mutableStateOf<androidx.compose.ui.graphics.ImageBitmap?>(null) }
    TextButton(onClick = { open = !open }) { Text(title) }
    if (open) Column(Modifier.padding(horizontal = 12.dp)) {
        SpectrumPicker(if (selected == 0) inherited else selected,
            stringResource(Res.string.color_reset), stringResource(Res.string.image_eyedropper),
            { change(default) }, {
                IosImages.pick({ bytes ->
                    sample = org.jetbrains.skia.Image.makeFromEncoded(bytes).toComposeImageBitmap()
                    true
                }, {})
            }, sample, { sample = null }, change)
    }
}

@Composable
internal fun DiagnosticsOptions() {
    val context = LocalAppContext.current
    val scope = rememberCoroutineScope()
    var checking by remember { mutableStateOf(false) }
    var release by remember { mutableStateOf<ReleaseInfo?>(null) }
    val copied = stringResource(Res.string.support_copied)
    val failed = stringResource(Res.string.error_network)
    Panel {
        IosRow(Res.drawable.ic_share, stringResource(Res.string.ios_metrics)) {
            val device = UIDevice.currentDevice
            val report = buildJsonObject {
                put("app", NSBundle.mainBundle.bundleIdentifier.orEmpty())
                put("version", appVersionName(context).orEmpty())
                put("ios", device.systemVersion)
                put("device", device.model)
                put("language", Prefs.language)
                put("user", Prefs.userUrn)
                put("username", Prefs.username)
                put("star", Prefs.star)
                put("offline", Prefs.offline)
                put("api", Api.API_BASE)
                put("stream", Api.STREAM_BASE)
                put("node", Endpoints.activeNode)
                put("downloads", Downloads.downloaded.size)
            }
            copyText(context, report.toString())
            Toasts.show(copied)
        }
        if (checking) CircularProgressIndicator(Modifier.padding(12.dp)) else IosRow(Res.drawable.ic_refresh, stringResource(Res.string.ios_check_update)) {
            scope.launch {
                checking = true
                try { release = Api.latestRelease(ios = true); if (release == null) Toasts.show(failed) }
                finally { checking = false }
            }
        }
        release?.let { info ->
            var showUpdatePrompt by remember(info.tag) { mutableStateOf(false) }
            if (isNewerVersion(info.tag, appVersionName(context).orEmpty())) {
                IosRow(Res.drawable.ic_download, stringResource(Res.string.new_version, info.tag)) {
                    Updater.asset = Updater.pick(context, info.assets)
                    Updates.notes = info.notes
                    showUpdatePrompt = true
                }
                if (showUpdatePrompt) {
                    UpdatePrompt(info.tag, info.url) { showUpdatePrompt = false }
                }
            } else Hint(stringResource(Res.string.ios_current_version))
        }
    }
}
