package com.scd.android

import kotlin.concurrent.Volatile
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

object SessionGuard {

    var signedIn by mutableStateOf(false)
        private set

    fun init() {
        signedIn = Api.sessionId != null
    }

    fun signIn(context: PlatformContext, sessionId: String) {
        Api.storeSession(sessionId)
        signedIn = true
    }

    fun signOut(context: PlatformContext, controller: QueuePlayer?) {
        val sid = Api.sessionId
        if (sid != null) AppScope.scope.launch { Api.logout(sid) }
        PlatformHooks.wiper.wipe(context, controller)
        signedIn = false
    }

    fun dropLocal(context: PlatformContext, controller: QueuePlayer?) {
        PlatformHooks.wiper.wipe(context, controller)
        signedIn = false
    }

    suspend fun handleExpired(context: PlatformContext, controller: QueuePlayer?) {
        if (!SessionState.expired) return
        val stream = SessionState.fromStream
        val recentlyRefreshed = nowMillis() - SessionState.lastRefreshAt < 10 * 60_000L
        if (stream && !recentlyRefreshed) {
            val code = Api.refreshSession()
            if (code == 200) {
                SessionState.lastRefreshAt = nowMillis()
                SessionState.consume()
                Logs.add("auth", "stream 401 → session refreshed")
                PlatformHooks.forgetResolvedStreams()
                withContext(Dispatchers.Main) {
                    controller?.let { c ->
                        if (c.failed || c.idle) {
                            c.prepare()
                            c.play()
                        }
                    }
                }
                return
            }
            if (code != 401) {
                SessionState.consume()
                Logs.add("auth", "refresh unavailable (code $code), keeping session")
                return
            }
        }
        val valid = Api.sessionValid()
        SessionState.consume()
        when {
            valid == false -> {
                Logs.add("auth", "session not authenticated${if (stream) " (stream 401)" else ""} → sign in again")
                withContext(Dispatchers.Main) { dropLocal(context, controller) }
            }
            stream && valid == true -> Logs.add("auth", "stream 401 while session is valid")
            else -> Logs.add("auth", "401 ignored, session check: $valid")
        }
    }
}

object BrowserLogin {
    var busy by mutableStateOf(false)
        private set
    var status by mutableStateOf<String?>(null)
        private set

    suspend fun run(context: PlatformContext) {
        if (busy) return
        busy = true
        status = null
        try {
            val login = Api.authLogin()
            openInBrowser(context, login.url)
            status = Strings.get("login_waiting")
            val deadline = nowMillis() + 5 * 60_000
            while (nowMillis() < deadline) {
                delay(2_000)
                val st = runCatching { Api.authLoginStatus(login.loginRequestId) }.getOrNull() ?: continue
                when (st.status) {
                    "completed" -> st.sessionId?.let {
                        SessionGuard.signIn(context, it)
                        status = null
                        return
                    }
                    "failed", "expired" -> {
                        status = Strings.get("login_failed") + (st.error?.let { ": $it" } ?: "")
                        return
                    }
                }
            }
            status = Strings.get("login_timeout")
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            status = Strings.get("error_network") + "\n" + (e.message ?: "")
        } finally {
            busy = false
        }
    }
}

object LinkClaims {

    suspend fun accountName(pull: Boolean): String? {
        if (!pull) return null
        return runCatching { Api.authStatus() }.getOrNull()?.username?.takeIf { it.isNotBlank() }
    }

    suspend fun claim(context: PlatformContext, token: String, pull: Boolean, controller: QueuePlayer?) {
        val res = runCatching { Api.linkClaim(token, pull = pull) }
        val sid = res.getOrNull()?.sessionId
        withContext(Dispatchers.Main) {
            when {
                pull && res.isSuccess -> {
                    Logs.add("qr", "pull link: other device signed in")
                    showToast(context, Strings.get("link_pull_done"))
                }
                !pull && sid != null -> {
                    if (SessionGuard.signedIn) PlatformHooks.wiper.wipe(context, controller)
                    SessionGuard.signIn(context, sid)
                }
                else -> {
                    val err = res.exceptionOrNull()
                    Logs.add("qr", "link claim failed (${if (pull) "pull" else "push"}): " + (err?.message ?: "no session"))
                    val code = (err as? ApiHttpException)?.code
                    showToast(context, Strings.get(if (code == 400 || code == 404) "link_expired" else "login_failed"))
                }
            }
            PendingLink.clear()
        }
    }
}

object Startup {
    private var job: kotlinx.coroutines.Job? = null
    @Volatile
    private var done = false
    @Volatile
    private var onlineDone = false

    fun reset() {
        job?.cancel()
        job = null
        done = false
        onlineDone = false
    }

    fun run(context: PlatformContext) {
        val app = context
        if (!done) {
            done = true
            HistoryOutbox.kick()
            WaveState.restore()
            Tiles.restore()
            AppScope.scope.launch {
                launch { Dislikes.seed() }
                launch { BlockedArtists.refresh() }
            }
        }
        if (onlineDone || Prefs.offline) return
        onlineDone = true
        job = AppScope.scope.launch {
            launch { Auras.loadMine() }
            launch { NickStyles.loadMine() }
            launch { UserTags.loadMine() }
            launch { runCatching { Api.subscription() }.onSuccess { Prefs.saveStar(it.premium) } }
            launch { runCatching { PartnerRefFlow.flushPending() } }
            launch {
                val session = Api.sessionId
                val delays = longArrayOf(2_000L, 5_000L)
                for (attempt in 0..delays.size) {
                    if (Prefs.offline || Api.sessionId != session) break
                    val result = runCatching { Api.me() }
                    val me = result.getOrNull()
                    if (me != null) {
                        me.urn?.takeIf { it.isNotEmpty() }?.let { Prefs.saveUserUrn(it); Prefs.saveProfileLink(it, me.permalink_url) }
                        break
                    }
                    val err = result.exceptionOrNull()
                    if (err is ApiHttpException && (err.code == 401 || err.code == 403)) break
                    if (attempt < delays.size) delay(delays[attempt])
                }
            }
            launch {
                delay(600)
                runCatching { Library.refreshLikes() }
                delay(5_000)
                PlatformHooks.afterLikesSynced(app)
            }
            launch {
                delay(1_500)
                LocalPlaylists.sync()
                runCatching { Api.likedPlaylists() }
                delay(400)
                runCatching { Api.history() }
                delay(15_000)
                PlaylistPrefetch.run()
            }
            launch {
                delay(8_000)
                Downloads.backfillArt()
            }
        }
    }
}

object Health {
    private val kicks = kotlinx.coroutines.channels.Channel<Unit>(kotlinx.coroutines.channels.Channel.CONFLATED)

    @Volatile
    private var confirmedUntil = 0L

    internal val relayConfirmed: Boolean get() = monoNanos() / 1_000_000 < confirmedUntil

    fun kick() {
        confirmedUntil = 0L
        kicks.trySend(Unit)
    }

    var onAutoOffline: (Boolean) -> Unit = {}

    var noInternet by mutableStateOf(false)
        private set
    var serverDown by mutableStateOf(false)
        private set

    suspend fun watch(context: PlatformContext) {
        val health = RelayHealth()
        while (true) {
            kicks.tryReceive()
            val wasOffline = Prefs.offline
            if (!health.shouldProbe(Prefs.offlineManual, wasOffline, Prefs.autoOffline)) {
                noInternet = false
                serverDown = false
                health.reset()
                kicks.receive()
                continue
            }
            val net = hasNetwork(context)
            val started = monoNanos() / 1_000_000
            val mode = Endpoints.relayMode
            val active = Endpoints.activeNode
            val relays = Endpoints.relayNodes
            val preferred = mode.takeIf { it in relays || it in ProRelay.nodes }
            var effectiveRelays = relays
            var node = health.find(
                active.takeUnless { it == Endpoints.DIRECT } ?: relays.first(),
                preferred, relays, !net || wasOffline, started, ProRelay.nodes, Api::healthOk,
            )
            if (node == null && net && Endpoints.refreshRelays(60_000L)) {
                val updated = Endpoints.relayNodes
                val added = updated.filter { it !in effectiveRelays }
                effectiveRelays = updated
                if (added.isNotEmpty()) {
                    node = health.find(added.first(), preferred, added, true, monoNanos() / 1_000_000, emptyList(), Api::healthOk)
                }
            }
            val netChanged = net != hasNetwork(context)
            val modeChanged = mode != Endpoints.relayMode
            if (netChanged || modeChanged) {
                health.reset()
                continue
            }
            if (kicks.tryReceive().isSuccess || active != Endpoints.activeNode || effectiveRelays != Endpoints.relayNodes ||
                Prefs.offlineManual || wasOffline != Prefs.offline) continue

            if (node != null && node != active) Endpoints.useHealthyRelay(node)
            val finished = monoNanos() / 1_000_000
            confirmedUntil = if (!net && node != null) finished + 15_000L else 0L
            val down = health.unavailable(started, finished, node != null)
            noInternet = down && !net
            serverDown = down && net
            if (Prefs.autoOffline) {
                if (!wasOffline && down) {
                    Prefs.setOfflineAuto(true)
                    Logs.add("net", "all relays unreachable → offline mode")
                    runCatching { onAutoOffline(true) }
                } else if (wasOffline && node != null) {
                    Prefs.setOfflineAuto(false)
                    Logs.add("net", "relay $node reachable → online")
                    runCatching { onAutoOffline(false) }
                    Startup.run(context)
                    PlaylistPrefetch.run()
                }
            }
            if (node != null && !Prefs.offline) Likes.sync()
            val delayMs = when {
                !net && down -> 30_000L
                node == null -> 4_000L
                else -> 12_000L
            }
            kotlinx.coroutines.withTimeoutOrNull(delayMs) { kicks.receive() }
        }
    }
}

object Updates {
    var available by mutableStateOf<Pair<String, String>?>(null)
        private set
    var notes by mutableStateOf("")
    @Volatile
    private var checked = false

    suspend fun check(context: PlatformContext) {
        if (checked || Prefs.offline) return
        checked = true
        val current = appVersionName(context) ?: return
        val latest = Api.latestRelease(ios = appEdition(context) == "ios") ?: return
        if (isNewerVersion(latest.tag, current)) {
            Updater.asset = Updater.pick(context, latest.assets)
            notes = latest.notes
            available = latest.tag to latest.url
        }
    }
}

object PositionTicker {
    suspend fun run(controller: QueuePlayer) {
        while (true) {
            NowPlaying.position = controller.positionMs
            NowPlaying.duration = controller.durationMs
            WaveState.remember(controller.currentUrn, NowPlaying.position)
            delay(if (controller.isPlaying) 250 else 1000)
        }
    }
}
