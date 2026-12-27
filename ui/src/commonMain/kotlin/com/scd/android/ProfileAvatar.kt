package com.scd.android

import androidx.compose.runtime.*
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.sync.withLock
import okio.Path.Companion.toPath
import coil3.fetch.SourceFetchResult
import okio.FileSystem
import org.jetbrains.compose.resources.decodeToImageBitmap

private val avatarWrites = kotlinx.coroutines.sync.Mutex()

val LocalProfileAvatar = compositionLocalOf<String?> { null }

@Composable
fun ProfileAvatarHost(content: @Composable () -> Unit) {
    val session = Api.sessionId
    val offline = Prefs.offline || Health.noInternet
    val remote = Prefs.avatarUrl
    val account = Prefs.userUrn ?: session
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val root = Dirs.files
    var image by remember(session, account) { mutableStateOf<String?>(null) }

    LaunchedEffect(session, offline, lifecycle) {
        if (session != null && !offline) lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                Library.refreshProfile(false)
                delay(86_400_000L)
            }
        }
    }
    LaunchedEffect(session, account, remote, offline, lifecycle) {
        if (session == null || account == null || remote.isNullOrBlank()) {
            image = null
            return@LaunchedEffect
        }
        val cache = ProfileAvatarCache(root.toPath(), account)
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            var entry = withContext(IoDispatcher) {
                try { cache.read() } catch (_: okio.IOException) { null }
            }
            image = entry?.path?.toString()
            if (offline) return@repeatOnLifecycle
            while (true) {
                try {
                    if (entry?.fresh(remote, nowMillis()) != true) {
                        val url = Api.artworkUrl(remote, "t300x300") ?: return@repeatOnLifecycle
                        entry = withContext(IoDispatcher) {
                            val bytes = fetchProfileAvatar(url)
                            avatarWrites.withLock { cache.save(remote, bytes, nowMillis()) }
                        }
                        image = entry.path.toString()
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    delay(60_000L)
                    continue
                }
                delay(86_400_000L)
            }
        }
    }
    CompositionLocalProvider(LocalProfileAvatar provides (image ?: remote?.takeIf { session != null && !offline }), content = content)
}

private suspend fun fetchProfileAvatar(url: String): ByteArray {
    val result = ScImageFetcher(url, FileSystem.SYSTEM).fetch() as SourceFetchResult
    return result.source.use { source ->
        val bytes = source.source().readByteArray()
        require(bytes.size in 1..4_194_304)
        val image = bytes.decodeToImageBitmap()
        require(image.width > 0 && image.height > 0)
        bytes
    }
}
