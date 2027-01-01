package com.scd.android

import com.scd.android.res.*
import org.jetbrains.compose.resources.DrawableResource
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import sh.calvin.reorderable.ReorderableItem
import sh.calvin.reorderable.rememberReorderableLazyListState
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.hazeSource

@Composable
fun PlayerGlass(controller: QueuePlayer, onClose: () -> Unit) {
    if (Prefs.keepPlayerAwake) KeepPlayerAwake()
    val p = LocalGlass.current
    val fx = LocalFx.current
    val nav = LocalNav.current
    val context = LocalAppContext.current
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val urn = NowPlaying.urn
    val art = NowPlaying.artworkUri
    val artColor = rememberArtColor(art)
    val glow = artColor ?: p.accent
    val hasClip = hasTrackVideo(urn)
    val backgroundClip = hasClip && Prefs.videoBehind
    val showCover = !backgroundClip || Prefs.coverOpacity > 0
    val immersive = Prefs.immersiveArtwork && art != null && !hasClip
    var showLyrics by remember { mutableStateOf(false) }
    var showEq by remember { mutableStateOf(false) }
    var showTogether by remember { mutableStateOf(false) }
    var showSleep by remember { mutableStateOf(false) }
    var showOutput by remember { mutableStateOf(false) }
    var showMenu by remember { mutableStateOf(false) }
    var showQueue by remember { mutableStateOf(false) }
    var showComments by remember { mutableStateOf(false) }
    var picking by remember { mutableStateOf<Track?>(null) }
    var artistChoices by remember(urn) { mutableStateOf<List<TrackArtistLink>?>(null) }
    val dragY = remember { Animatable(0f) }
    val preview = rememberQueuePreview(controller)
    val queueCount = controller.itemCount
    val queueCurrent = preview.currentIndex
    val upcomingQueueArt = remember(queueCurrent, queueCount, NowPlaying.urn, NowPlaying.queueRevision) {
        if (queueCount <= 0 || queueCurrent !in 0 until queueCount) emptyList()
        else {
            val from = (queueCurrent - 1).coerceAtLeast(0)
            val to = (queueCurrent + QUEUE_ART_PRELOAD_STEPS).coerceAtMost(queueCount - 1)
            (from..to).map { idx -> controller.trackAt(idx)?.artModel("t250x250") }
        }
    }
    PreloadQueueArtwork(upcomingQueueArt, 40.dp)
    val swipe = rememberTrackSwipeFade(preview)
    val heart = remember(urn) { Animatable(0f) }
    val superHeart = remember(urn) { Animatable(0f) }

    PlatformBackHandler(onBack = onClose)

    var fullTrack by remember(urn) { mutableStateOf<Track?>(null) }
    LaunchedEffect(urn) {
        val u = urn ?: return@LaunchedEffect
        if (!Prefs.offline && isScUrn(u)) fullTrack = runCatching { playerTrackDetails(u) }.getOrNull()
    }
    var offlineQuality by remember(urn) { mutableStateOf(urn?.let { Downloads.cachedQuality(it) }) }
    LaunchedEffect(urn, Downloads.downloaded) {
        val u = urn ?: return@LaunchedEffect
        if (Downloads.isDownloaded(u)) offlineQuality = Downloads.quality(u)
    }

    val apiDuration = maxOf(fullTrack?.displayDuration ?: 0L, urn?.let { DurationCache.get(it) } ?: 0L)
    fun effectiveDuration(): Long {
        val player = NowPlaying.duration
        return when {
            player <= 0L -> apiDuration
            apiDuration > 45_000L && player < apiDuration - 10_000L -> apiDuration
            else -> player
        }
    }
    fun seekFraction(frac: Float) {
        val d = effectiveDuration()
        if (d <= 0L) return
        var target = (frac * d).toLong()
        val real = controller.durationMs
        if (real > 0L && target > real - 500L) target = (real - 500L).coerceAtLeast(0L)
        controller.seekTo(target)
    }
    fun currentTrack(): Track? = fullTrack?.takeIf { it.urn == urn } ?: controller.currentTrack

    val pureBlack = OledGuard.pureBlackActive(p.dark, Prefs.oledPureBlack)
    val oled = rememberOledPlayerState(
        active = !showLyrics && !showEq && !showMenu && !showQueue && !showSleep &&
            !showTogether && !showOutput && artistChoices == null && picking == null,
    )
    val oledBgAlpha by animateFloatAsState(if (oled.idleDimmed) 1f else 0f, tween(600), label = "oledBg")
    val oledSecAlpha by animateFloatAsState(if (oled.idleDimmed) OledGuard.IDLE_SECONDARY_ALPHA else 1f, tween(600), label = "oledSec")
    val oledPriAlpha by animateFloatAsState(if (oled.idleDimmed) OledGuard.IDLE_PRIMARY_ALPHA else 1f, tween(600), label = "oledPri")

    Box(
        Modifier
            .fillMaxSize()
            .oledTouchReset(oled.onTouch)
            .offset { IntOffset(0, dragY.value.roundToInt().coerceAtLeast(0)) }
            .clipToBounds()
            .clickable(interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }, indication = null) {},
    ) {
        val showPlayerBg = Prefs.playerBackgroundImage
        val playerArtTint = p.dark && !pureBlack && p.bgColors == null && (!showPlayerBg || Prefs.backgroundImage == null)
        val playerHaze = if (fx.blur && !pureBlack) remember { HazeState() } else null
        Box(Modifier.fillMaxSize().then(if (playerHaze != null) Modifier.hazeSource(playerHaze) else Modifier)) {
            if (backgroundClip) {
                TrackCoverPager(swipe, preview, Modifier.fillMaxSize(), currentTrack()) { md ->
                    ImmersiveBackdrop(md.visibleArtModel())
                }
                ImmersiveVeil()
            } else if (immersive) {
                TrackCoverPager(swipe, preview, Modifier.fillMaxSize(), currentTrack(), zoom = 108, playVideo = false) { md ->
                    ImmersiveBackdrop(md.visibleArtModel())
                }
                ImmersiveVeil()
            } else ArtBackdrop(
                glow = artColor,
                showBackgroundImage = showPlayerBg,
                backgroundBlurRadiusOverride = Prefs.effectivePlayerBgBlurRadius,
                backgroundDimOverride = Prefs.effectivePlayerBgDim,
                active = !showLyrics,
            )
            if (backgroundClip || immersive || playerArtTint) Box(
                Modifier.fillMaxSize().drawWithCache {
                    val center = Offset(size.width * 0.5f, size.height * 0.3f)
                    val radius = size.width * 0.9f
                    val brush = Brush.radialGradient(
                        listOf(glow.copy(alpha = if (p.dark) 0.32f else 0.18f), Color.Transparent),
                        center = center,
                        radius = radius,
                    )
                    onDrawBehind {
                        drawCircle(brush, radius = radius, center = center)
                    }
                },
            )
            if (oledBgAlpha > 0f) {
                Box(Modifier.fillMaxSize().graphicsLayer { alpha = oledBgAlpha }.background(Color.Black))
            }
        }

        androidx.compose.runtime.CompositionLocalProvider(LocalBackdropHaze provides playerHaze) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
        val bars = with(density) {
            (WindowInsets.statusBars.getTop(this) + WindowInsets.navigationBars.getBottom(this)).toDp()
        }
        val cap = minOf(maxWidth - 32.dp, 420.dp)
        val artSide = (maxHeight - bars - 470.dp).coerceAtMost(cap).coerceAtLeast(minOf(150.dp, cap))
        Column(
            Modifier
                .fillMaxSize()
                .graphicsLayer {
                    translationX = oled.shiftXdp.dp.toPx()
                    translationY = oled.shiftYdp.dp.toPx()
                }
                .windowInsetsPadding(WindowInsets.statusBars)
                .windowInsetsPadding(WindowInsets.navigationBars)
                .pointerInput(Unit) {
                    val threshold = with(density) { 140.dp.toPx() }
                    var total = Offset.Zero
                    detectDragGestures(
                        onDragStart = { total = Offset.Zero },
                        onDragEnd = {
                            scope.launch {
                                if (dragY.value > threshold) onClose() else dragY.animateTo(0f, tween(320, easing = EaseApple))
                            }
                        },
                        onDragCancel = { scope.launch { dragY.animateTo(0f) } },
                        onDrag = { change, amount ->
                            total += amount
                            if (total.y > 0 && abs(total.y) > abs(total.x)) {
                                change.consume()
                                scope.launch { dragY.snapTo(total.y) }
                            }
                        },
                    )
                }
                .padding(horizontal = 16.dp),
        ) {
            Row(Modifier.fillMaxWidth().padding(top = 8.dp).graphicsLayer { alpha = oledSecAlpha }, verticalAlignment = Alignment.CenterVertically) {
                IconOrb(Res.drawable.ic_chevron_down, stringResource(Res.string.cd_close), modifier = Modifier.artworkHalo(immersive, p.text), size = 48.dp, onClick = onClose)
                Column(
                    Modifier
                        .weight(1f)
                        .padding(horizontal = 8.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .clickable { showQueue = true }
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Eyebrow(stringResource(Res.string.now_playing), color = p.text3)
                    Spacer(Modifier.height(3.dp))
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(sourceLabel(controller), style = GlassType.small.copy(fontWeight = FontWeight.SemiBold, fontSize = 13.5.sp).overArtwork(immersive, p.text), color = p.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Icon(painterResource(Res.drawable.ic_chevron_down), null, tint = p.text2, modifier = Modifier.size(13.dp))
                    }
                }
                IconOrb(Res.drawable.ic_more_vert, stringResource(Res.string.cd_more), modifier = Modifier.artworkHalo(immersive, p.text), size = 48.dp, onClick = { showMenu = true })
            }

            Spacer(Modifier.weight(0.6f))

            Box(Modifier.fillMaxWidth().graphicsLayer { alpha = oledPriAlpha }, contentAlignment = Alignment.Center) {
                Box(
                    Modifier
                        .then(if (immersive) Modifier.fillMaxWidth().height(artSide) else Modifier.size(artSide))
                        .then(if (immersive || !showCover || !fx.glow) Modifier else Modifier.shadow(40.dp, RoundedCornerShape(30.dp), clip = false, ambientColor = glow, spotColor = glow))
                        .pointerInput(urn, preview) {
                            val threshold = with(density) { 90.dp.toPx() }
                            detectHorizontalDragGestures(
                                onDragStart = {
                                    val travel = size.width / 0.7f
                                    swipe.begin(preview, threshold, travel, travel)
                                },
                                onDragEnd = { swipe.finish(controller) },
                                onDragCancel = { swipe.cancel() },
                                onHorizontalDrag = { change, dx -> change.consume(); swipe.drag(dx) },
                            )
                        }
                        .pointerInput(urn) {
                            detectMultiTapGestures(
                                onDoubleTap = {
                                    val t = currentTrack()?.takeUnless { it.external } ?: return@detectMultiTapGestures
                                    scope.launch { if (!Likes.isLiked(t.urn)) Likes.toggle(t) }
                                    scope.launch {
                                        heart.snapTo(0f)
                                        heart.animateTo(1f, tween(650, easing = EaseApple))
                                        heart.animateTo(0f, tween(300))
                                    }
                                },
                                onTripleTap = {
                                    val t = currentTrack()?.takeUnless { it.external } ?: return@detectMultiTapGestures
                                    scope.launch {
                                        superHeart.snapTo(0f)
                                        superHeart.animateTo(1f, tween(650, easing = EaseApple))
                                        superHeart.animateTo(0f, tween(300))
                                    }
                                    scope.launch {
                                        val msgRes = when {
                                            Prefs.offline -> Res.string.offline_mode_on
                                            Likes.isSuperliked(t.urn) -> null
                                            else -> try {
                                                if (Likes.setSuperlike(t, true)) Res.string.superliked else Res.string.superlike_failed
                                            } catch (e: kotlinx.coroutines.CancellationException) {
                                                throw e
                                            } catch (e: Exception) {
                                                if (e is ApiHttpException && e.serviceCode == "superlike_limit_reached") Res.string.superlike_limit
                                                else Res.string.superlike_failed
                                            }
                                        }
                                        if (msgRes != null) {
                                            showToast(context, text(msgRes))
                                        }
                                    }
                                },
                            )
                        },
                ) {
                    if (!immersive && showCover) {
                        TrackCoverPager(swipe, preview, Modifier.matchParentSize().graphicsLayer { alpha = if (backgroundClip) Prefs.coverOpacity / 100f else 1f }, currentTrack(), corner = 30.dp, tilt = true, playVideo = !backgroundClip) { md ->
                            Artwork(md.visibleArtModel(), Modifier.size(artSide), corner = 30.dp)
                        }
                    }

                    Icon(
                        painterResource(Res.drawable.ic_heart_filled),
                        null,
                        tint = Color.White,
                        modifier = Modifier
                            .align(Alignment.Center)
                            .size(96.dp)
                            .graphicsLayer {
                                alpha = heart.value
                                val s = 0.6f + 0.6f * heart.value
                                scaleX = s
                                scaleY = s
                            },
                    )
                    Icon(
                        painterResource(Res.drawable.ic_superlike),
                        null,
                        tint = Color(0xFFFFB800),
                        modifier = Modifier
                            .align(Alignment.Center)
                            .size(96.dp)
                            .graphicsLayer {
                                alpha = superHeart.value
                                val s = 0.6f + 0.6f * superHeart.value
                                scaleX = s
                                scaleY = s
                            },
                    )
                }
            }

            Spacer(Modifier.weight(0.5f))

            Row(Modifier.graphicsLayer { alpha = oledPriAlpha }, verticalAlignment = Alignment.CenterVertically) {
                SlidingTrack(swipe, preview.current, Modifier.weight(1f)) { md ->
                  Column {
                    val artistTrack = if (swipe.window == null || md === swipe.window?.current) currentTrack() else null
                    MarqueeFadeText(
                        text = artistTrack?.takeIf { it.enrichment != null || it.publisher_metadata != null }?.displayTitle ?: md.displayTitle,
                        style = GlassType.title.overArtwork(immersive, p.text),
                        color = p.text,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(4.dp))
                    if (artistTrack != null) {
                        TrackArtistNames(
                            artistTrack,
                            style = GlassType.body.copy(fontSize = 16.sp).overArtwork(immersive, p.text2),
                            color = p.text2,
                            enabled = !Prefs.offline && swipe.window == null,
                            fallbackName = md.artistLinks().joinToString(", ") { it.name },
                            onOpen = { target ->
                                onClose()
                                target.open()
                            },
                            onPickMultiple = { artistChoices = it },
                        )
                    } else {
                        Text(
                            md.artistLinks().joinToString(", ") { it.name },
                            style = GlassType.body.copy(fontSize = 16.sp).overArtwork(immersive, p.text2),
                            color = p.text2,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                }
                if (urn != null && isScUrn(urn)) {
                    Spacer(Modifier.width(12.dp))
                    val liked = Likes.isLiked(urn)
                    IconOrb(
                        if (liked) Res.drawable.ic_heart_filled else Res.drawable.ic_heart,
                        stringResource(if (liked) Res.string.notif_unlike else Res.string.notif_like),
                        size = 52.dp,
                        iconSize = 22.dp,
                        active = liked,
                    ) { currentTrack()?.let { t -> scope.launch { Likes.toggle(t) } } }
                }
            }

            Spacer(Modifier.height(14.dp))
            Box(Modifier.graphicsLayer { alpha = oledSecAlpha }) {
                PlayerChips(urn, currentTrack(), offlineQuality, onDownload = { currentTrack()?.let { Downloads.enqueue(context, listOf(it)) } })
            }
            Spacer(Modifier.height(14.dp))

            val samples = rememberWaveSamples(urn, NowPlaying.waveformUrl ?: fullTrack?.waveform_url, 72)
            Column(Modifier.graphicsLayer { alpha = oledPriAlpha }) {
                Waveform(
                    samples = samples,
                    progress = {
                        val d = effectiveDuration()
                        if (d > 0) NowPlaying.position.toFloat() / d else 0f
                    },
                    height = 52.dp,
                    reflection = fx.reflection,
                    onSeek = if (Together.isGuest) null else { f -> seekFraction(f) },
                )
                TimeRow(apiDuration, immersive)

                Spacer(Modifier.height(10.dp))
                if (Together.isGuest) {
                    GlassChip(stringResource(Res.string.together_you_guest), icon = Res.drawable.ic_lock)
                    Spacer(Modifier.height(8.dp))
                }
                Transport(controller, immersive)
            }
            Spacer(Modifier.weight(0.4f))
            Spacer(Modifier.height(12.dp))

            Box(Modifier.graphicsLayer { alpha = oledSecAlpha }) {
                BottomDock(
                    lyrics = !Prefs.offline || urn?.startsWith("youtube:tracks:") == true,
                    radioBusy = Playback.radioBusy,
                    eqOn = Prefs.eqEnabled || SpeedPitch.active,
                    disliked = urn != null && Dislikes.isDisliked(urn),
                    onLyrics = { showLyrics = true },
                    onRadio = {
                        val seed = currentTrack() ?: return@BottomDock
                        showToast(context, text(Res.string.radio_starting))
                        Playback.startTrackRadio(controller, seed) { added ->
                            if (added == 0) showToast(context, text(Res.string.radio_failed))
                        }
                    },
                    onEq = { showEq = true },
                    onDislike = {
                        currentTrack()?.let { t -> scope.launch { if (Dislikes.toggle(t)) controller.next() } }
                    },
                )
            }
            Spacer(Modifier.height(10.dp))
        }
        }
        }
    }

    if (showMenu) {
        val t = currentTrack()
        GlassSheet({ showMenu = false }, NowPlaying.title.ifBlank { null }) {
            SheetAction(Res.drawable.ic_music, stringResource(Res.string.queue)) {
                showMenu = false
                showQueue = true
            }
            if (!Prefs.offline && urn != null && isScUrn(urn)) {
                SheetAction(Res.drawable.ic_comment, stringResource(Res.string.comments_title)) {
                    showMenu = false
                    showComments = true
                }
            }
            if (!Prefs.offline || Together.room != null) {
                SheetAction(Res.drawable.ic_together, stringResource(Res.string.together_title)) {
                    showMenu = false
                    showTogether = true
                }
            }
            SheetAction(Res.drawable.ic_history, listOfNotNull(stringResource(Res.string.sleep_timer), sleepTimerShort()).joinToString(" · ")) {
                showMenu = false
                showSleep = true
            }
            SheetAction(Res.drawable.ic_speaker, stringResource(Res.string.output_title)) {
                showMenu = false
                showOutput = true
            }
            if (t != null) {
                rememberTrackAlbum(t, resolve = false)?.let { album ->
                    SheetAction(Res.drawable.ic_album, listOf(stringResource(Res.string.kind_album), album.title).filter { it.isNotBlank() }.joinToString(" · ")) {
                        showMenu = false
                        onClose()
                        nav.push(album.playlist?.let { Screen.PlaylistS(it) } ?: Screen.AlbumS(album.id))
                    }
                }
                SheetAction(Res.drawable.ic_plus, stringResource(Res.string.add_to_playlist)) {
                    showMenu = false
                    picking = t
                }
                t.permalink_url?.let { url ->
                    SheetAction(Res.drawable.ic_share, stringResource(Res.string.cd_share)) {
                        showMenu = false
                        shareText(context, url)
                    }
                }
                if (!Prefs.offline) {
                    val menuArtists = t.artistLinks().navigable()
                    when {
                        menuArtists.size > 1 -> {
                            SheetAction(Res.drawable.ic_user, stringResource(Res.string.search_artists)) {
                                showMenu = false
                                artistChoices = menuArtists
                            }
                        }
                        menuArtists.size == 1 -> {
                            val target = menuArtists.first().destination
                            SheetAction(Res.drawable.ic_user, stringResource(Res.string.to_artist)) {
                                showMenu = false
                                onClose()
                                target?.open()
                            }
                        }
                        else -> NowPlaying.artistUrn?.let { a ->
                            SheetAction(Res.drawable.ic_user, stringResource(Res.string.to_artist)) {
                                showMenu = false
                                onClose()
                                nav.push(Screen.ArtistS(a))
                            }
                        }
                    }
                }
                if (Downloads.isDownloaded(t.urn)) {
                    SheetAction(Res.drawable.ic_trash, stringResource(Res.string.cd_remove_download)) {
                        showMenu = false
                        scope.launch { Downloads.remove(t.urn) }
                    }
                }
            }
        }
    }
    if (showQueue) QueueSheet(controller, onDismiss = { showQueue = false })
    picking?.let { t -> PlaylistPickerSheet(t, onDismiss = { picking = null }) }
    artistChoices?.let { list ->
        GlassSheet({ artistChoices = null }, stringResource(Res.string.search_artists), Res.drawable.ic_user) {
            LazyColumn(Modifier.fillMaxWidth().heightIn(max = 360.dp)) {
                items(list.size) { index ->
                    val item = list[index]
                    val dest = item.destination ?: return@items
                    ArtistRowGlass(item.name, item.avatarUrl, stringResource(Res.string.artist_label)) {
                        artistChoices = null
                        onClose()
                        dest.open()
                    }
                }
            }
        }
    }
    if (showLyrics && urn != null) {
        GlassLyricsSheet(urn = urn, controller = controller, onClose = { showLyrics = false })
    }
    if (showEq) EqualizerModal(onDismiss = { showEq = false })
    if (showTogether) TogetherDialog { showTogether = false }
    if (showSleep) SleepTimerSheet { showSleep = false }
    if (showOutput) PlatformOutputDialog(onDismiss = { showOutput = false })
    if (showComments && urn != null && isScUrn(urn)) {
        TrackCommentsSheet(
            urn = urn,
            title = NowPlaying.title,
            onSeek = { ms -> controller.seekTo(ms) },
            onDismiss = { showComments = false },
        )
    }
}

@Composable
private fun sourceLabel(controller: QueuePlayer): String {
    val urn = NowPlaying.urn
    return when {
        urn != null && WaveFeedback.isOwned(urn) -> stringResource(Res.string.source_river)
        Playback.radioBusy || (NowPlaying.autoContinue && LocalRadio.trackRadioSeed != null) -> stringResource(Res.string.source_radio)
        urn != null && Downloads.isDownloaded(urn) && Prefs.offline -> stringResource(Res.string.downloads)
        else -> {
            val count = controller.itemCount
            if (count > 1) stringResource(Res.string.source_queue, controller.currentIndex + 1, count) else stringResource(Res.string.source_track)
        }
    }
}

@Composable
private fun PlayerChips(urn: String?, track: Track?, offlineQuality: String?, onDownload: () -> Unit) {
    val p = LocalGlass.current
    val genre = (NowPlaying.genre ?: track?.genre)?.takeIf { it.isNotBlank() }
    val saved = urn != null && Downloads.isDownloaded(urn)
    val busy = urn != null && (urn in Downloads.inProgress || urn in Downloads.queued)
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (genre != null) GlassChip(genre, dot = genreColor(genre.lowercase()))
        if (Prefs.streamTags || Prefs.streamDebug) GlassChip(qualityText(urn, saved, offlineQuality), mono = true)
        if (YouTubeUrn.matches(urn)) GlassChip(stringResource(Res.string.youtube_badge), dot = YouTubeNeon.core)
        when {
            saved -> GlassChip(stringResource(Res.string.offline_chip), icon = Res.drawable.ic_download)
            busy -> Row(
                Modifier.glass(CircleShape, p, shadow = 0.dp, sheen = false).padding(horizontal = 12.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                CircularProgressIndicator(Modifier.size(12.dp), color = p.accent, strokeWidth = 1.5.dp)
                Spacer(Modifier.width(6.dp))
                Text(stringResource(Res.string.downloading), style = GlassType.small, color = p.text)
            }
            urn != null && !Prefs.offline -> GlassChip(stringResource(Res.string.cd_download), icon = Res.drawable.ic_download, onClick = onDownload)
        }
        if (StreamStatus.isProtected(urn)) {
            GlassChip(stringResource(Res.string.stream_protected), icon = Res.drawable.ic_lock, iconTint = p.text2)
        }
        TrackClipChip(urn = urn, track = track, glass = true)
    }
}

private fun qualityText(urn: String?, saved: Boolean, offlineQuality: String?): String {
    if (saved && offlineQuality != null) {
        val parts = offlineQuality.split(' ')
        val tier = parts.firstOrNull()?.takeIf { it != "?" } ?: "SQ"
        val kbps = parts.getOrNull(1)?.removeSuffix("k")?.toIntOrNull()
        return if (kbps != null) "$tier · $kbps kbps" else tier
    }
    return StreamInfo.badge(urn)
}

@Composable
private fun TimeRow(apiDuration: Long, immersive: Boolean) {
    val p = LocalGlass.current
    val player = NowPlaying.duration
    val d = when {
        player <= 0L -> apiDuration
        apiDuration > 45_000L && player < apiDuration - 10_000L -> apiDuration
        else -> player
    }
    val pos = NowPlaying.position.coerceAtMost(if (d > 0) d else Long.MAX_VALUE)
    Row(Modifier.fillMaxWidth().padding(top = 4.dp)) {
        Text(formatDuration(pos), style = GlassType.mono.copy(fontSize = 12.sp).overArtwork(immersive, p.text), color = p.text)
        Spacer(Modifier.weight(1f))
        Text(if (d > 0) "-" + formatDuration((d - pos).coerceAtLeast(0L)) else "--:--", style = GlassType.mono.copy(fontSize = 12.sp).overArtwork(immersive, p.text), color = p.text3)
    }
}

@Composable
private fun Transport(controller: QueuePlayer, immersive: Boolean) {
    val p = LocalGlass.current
    val context = LocalAppContext.current
    val wave = ShuffleQueue.isWave(NowPlaying.urn)
    val shuffle = NowPlaying.shuffle && !wave
    val repeat = NowPlaying.repeatMode
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
        PlainButton(immersive, 
            if (shuffle) Res.drawable.ic_shuffle_on else Res.drawable.ic_shuffle,
            stringResource(if (shuffle) Res.string.notif_shuffle_on else Res.string.notif_shuffle),
            tint = if (shuffle) p.accent else if (wave) p.text3.copy(alpha = 0.4f) else p.text2,
            dot = shuffle,
        ) {
            if (wave) showToast(context, text(Res.string.shuffle_wave_off)) else controller.shuffle = !shuffle
        }
        PlainButton(immersive, Res.drawable.ic_prev, stringResource(Res.string.cd_prev), size = 34.dp, tint = p.text) { controller.previous() }
        PlayOrb(NowPlaying.isPlaying, 80.dp, enabled = !Together.isGuest) { if (controller.isPlaying || controller.playWhenReady) controller.pause() else controller.play() }
        PlainButton(immersive, Res.drawable.ic_next, stringResource(Res.string.cd_next), size = 34.dp, tint = p.text) { controller.next() }
        Box(contentAlignment = Alignment.Center) {
            PlainButton(immersive, 
                Res.drawable.ic_repeat,
                stringResource(Res.string.cd_repeat),
                tint = if (repeat != REPEAT_OFF) p.accent else p.text2,
                dot = repeat != REPEAT_OFF,
            ) {
                controller.repeatMode = when (repeat) {
                    REPEAT_OFF -> REPEAT_ALL
                    REPEAT_ALL -> REPEAT_ONE
                    else -> REPEAT_OFF
                }
            }
            if (repeat == REPEAT_ONE) {
                Text("1", style = GlassType.eyebrow.copy(fontSize = 9.sp), color = p.accent, modifier = Modifier.align(Alignment.TopEnd).padding(top = 6.dp, end = 6.dp))
            }
        }
    }
}

@Composable
private fun PlainButton(immersive: Boolean, icon: DrawableResource, label: String, size: androidx.compose.ui.unit.Dp = 24.dp, tint: Color, dot: Boolean = false, enabled: Boolean = !Together.isGuest, onClick: () -> Unit) {
    val p = LocalGlass.current
    Box(
        Modifier.size(56.dp).graphicsLayer { alpha = if (enabled) 1f else 0.35f }.clip(CircleShape).pressable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(painterResource(icon), label, tint = tint, modifier = Modifier.size(size).artworkHalo(immersive, tint))
        if (dot) {
            Box(
                Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 6.dp)
                    .size(4.dp)
                    .clip(CircleShape)
                    .background(p.accent),
            )
        }
    }
}

@Composable
private fun BottomDock(
    lyrics: Boolean,
    radioBusy: Boolean,
    eqOn: Boolean,
    disliked: Boolean,
    onLyrics: () -> Unit,
    onRadio: () -> Unit,
    onEq: () -> Unit,
    onDislike: () -> Unit,
) {
    val p = LocalGlass.current
    Row(
        Modifier
            .fillMaxWidth()
            .height(72.dp)
            .dockGlass(RoundedCornerShape(26.dp), null)
            .padding(horizontal = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        DockAction(Res.drawable.ic_lyrics, stringResource(Res.string.dock_lyrics), enabled = lyrics, onClick = onLyrics)
        DockAction(Res.drawable.ic_mix, stringResource(Res.string.dock_radio), active = radioBusy || (NowPlaying.autoContinue && LocalRadio.trackRadioSeed != null), enabled = !radioBusy && !Together.isGuest, onClick = onRadio)
        DockAction(Res.drawable.ic_equalizer, stringResource(Res.string.equalizer), active = eqOn, onClick = onEq)
        DockAction(
            if (disliked) Res.drawable.ic_thumb_down_filled else Res.drawable.ic_thumb_down,
            stringResource(Res.string.not_that),
            tint = if (disliked) Color(0xFFFF6B6B) else null,
            enabled = !Together.isGuest,
            onClick = onDislike,
        )
    }
}

@Composable
private fun androidx.compose.foundation.layout.RowScope.DockAction(
    icon: DrawableResource,
    label: String,
    active: Boolean = false,
    enabled: Boolean = true,
    tint: Color? = null,
    onClick: () -> Unit,
) {
    val p = LocalGlass.current
    Column(
        Modifier
            .weight(1f)
            .fillMaxHeight()
            .padding(vertical = 6.dp)
            .clip(RoundedCornerShape(18.dp))
            .then(if (active) Modifier.background(Brush.verticalGradient(listOf(p.glowStrong.copy(alpha = 0.5f), p.glow.copy(alpha = 0.04f)))) else Modifier)
            .pressable(enabled = enabled, onClick = onClick)
            .graphicsLayer { alpha = if (enabled || active) 1f else 0.4f },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(painterResource(icon), label, tint = tint ?: if (active) p.accent else p.text, modifier = Modifier.size(21.dp))
        Spacer(Modifier.height(4.dp))
        Text(label, style = GlassType.small.copy(fontSize = 11.sp), color = if (active) p.text else p.text2, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

private data class QueueRowEntry(val uid: String, val index: Int, val track: Track)

@Composable
internal fun QueueSheet(controller: QueuePlayer, onDismiss: () -> Unit) {
    val p = LocalGlass.current
    val haptic = LocalHapticFeedback.current
    val guest = Together.isGuest
    var isDragging by remember { mutableStateOf(false) }
    var rev by remember { mutableIntStateOf(0) }
    val count = controller.itemCount
    val current = controller.currentIndex
    val seen = remember { mutableMapOf<String, Int>() }
    val items = remember(count, current, NowPlaying.urn, NowPlaying.queueRevision, rev) {
        val counts = mutableMapOf<String, Int>()
        (0 until count).mapNotNull { i ->
            val t = controller.trackAt(i) ?: return@mapNotNull null
            val occ = counts[t.urn] ?: 0
            counts[t.urn] = occ + 1
            val uid = "${t.urn}#$occ"
            seen[uid] = i
            QueueRowEntry(uid, i, t)
        }
    }
    var list by remember { mutableStateOf(items) }
    LaunchedEffect(items, isDragging) {
        if (!isDragging) list = items
    }
    val state = rememberLazyListState(initialFirstVisibleItemIndex = current.coerceAtLeast(0))
    val reorder = rememberReorderableLazyListState(state) { from, to ->
        val fromIdx = from.index
        val toIdx = to.index
        if (fromIdx in list.indices && toIdx in list.indices && fromIdx != toIdx) {
            list = list.toMutableList().apply { add(toIdx, removeAt(fromIdx)) }
            controller.move(fromIdx, toIdx)
            rev++
        }
    }
    PreloadQueueScrollArtwork(state, list.size, 40.dp) { idx ->
        list.getOrNull(idx)?.track?.artModel("t250x250")
    }
    GlassSheet(onDismiss, stringResource(Res.string.queue)) {
        if (list.isEmpty()) {
            EmptyState(Res.drawable.ic_music, stringResource(Res.string.queue_empty))
        } else {
            LazyColumn(Modifier.fillMaxWidth().heightIn(max = 480.dp), state = state) {
                itemsIndexed(list, key = { _, it -> it.uid }) { idx, entry ->
                    val item = entry.track
                    val isCurrent = idx == controller.currentIndex
                    ReorderableItem(reorder, key = entry.uid) { dragging ->
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 10.dp, vertical = 2.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .then(
                                    when {
                                        dragging -> Modifier.background(p.fillTop).shadow(8.dp, RoundedCornerShape(14.dp))
                                        isCurrent -> Modifier.background(p.glow)
                                        else -> Modifier
                                    },
                                )
                                .clickable(enabled = !guest) {
                                    controller.seekTo(idx, 0)
                                    controller.play()
                                }
                                .padding(end = 8.dp, top = 6.dp, bottom = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Box(
                                Modifier
                                    .width(36.dp)
                                    .height(44.dp)
                                    .then(
                                        if (!guest) {
                                            Modifier.draggableHandle(
                                                onDragStarted = {
                                                    isDragging = true
                                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                                },
                                                onDragStopped = { isDragging = false },
                                            )
                                        } else Modifier,
                                    ),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(painterResource(Res.drawable.ic_drag), stringResource(Res.string.reorder_handle), tint = p.text3, modifier = Modifier.size(18.dp))
                            }
                            Box(Modifier.size(40.dp)) {
                                Artwork(item.visibleArtModel("t250x250"), Modifier.size(40.dp), corner = 10.dp)
                                if (isCurrent) {
                                    Box(Modifier.size(40.dp).clip(RoundedCornerShape(10.dp)).background(Color.Black.copy(alpha = 0.4f)), contentAlignment = Alignment.Center) {
                                        EqBars(NowPlaying.isPlaying, Color.White, Modifier.width(16.dp).height(14.dp))
                                    }
                                }
                            }
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text(item.displayTitle, style = GlassType.rowTitle.copy(fontSize = 14.sp), color = if (isCurrent) p.accent else p.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(item.displayArtist, style = GlassType.small, color = p.text2, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            if (!isCurrent && !guest) {
                                Box(
                                    Modifier.size(38.dp).clip(CircleShape).clickable { controller.removeAt(idx); rev++ },
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(painterResource(Res.drawable.ic_clear), stringResource(Res.string.queue_remove), tint = p.text3, modifier = Modifier.size(16.dp))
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
private fun ImmersiveBackdrop(model: Any?) {
    val p = LocalGlass.current
    Box(Modifier.fillMaxSize().background(p.bg)) {
        coil3.compose.AsyncImage(
            model = model,
            contentDescription = null,
            contentScale = androidx.compose.ui.layout.ContentScale.Crop,
            modifier = Modifier.fillMaxSize().immersiveZoom(108),
        )
    }
}

@Composable
private fun ImmersiveVeil() {
    val p = LocalGlass.current
        Box(
            Modifier.fillMaxSize().background(
                Brush.verticalGradient(
                    0f to p.bg.copy(alpha = 0.35f),
                    0.32f to p.bg.copy(alpha = 0.05f),
                    0.55f to p.bg.copy(alpha = 0.45f),
                    1f to p.bg.copy(alpha = 0.94f),
                ),
            ),
        )
}
