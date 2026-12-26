package com.scd.android

import coil3.ImageLoader
import coil3.Uri
import coil3.decode.DataSource
import coil3.decode.ImageSource
import coil3.disk.DiskCache
import coil3.fetch.FetchResult
import coil3.fetch.Fetcher
import coil3.fetch.SourceFetchResult
import coil3.memory.MemoryCache
import coil3.request.Options
import coil3.request.crossfade
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.selects.select
import kotlinx.coroutines.withContext
import kotlinx.io.IOException
import okio.Buffer
import okio.FileSystem
import okio.Path.Companion.toPath

private var imageErrors = 0

private fun report(what: String) {
    if (imageErrors++ < 20) Logs.add("img", what)
}

class ScImageFetcher(
    private val url: String,
    private val fileSystem: FileSystem,
    private val diskCache: DiskCache? = null,
    private val cacheKey: String = url,
) : Fetcher {
    private sealed interface Outcome {
        class Success(val index: Int, val candidate: String, val direct: Boolean, val response: HttpResponse) : Outcome
        class HttpFail(val candidate: String, val direct: Boolean, val code: Int, val last: Boolean) : Outcome
        class Fail(val candidate: String, val direct: Boolean, val error: Exception) : Outcome
    }

    override suspend fun fetch(): FetchResult {
        diskCache?.openSnapshot(cacheKey)?.let { snapshot ->
            return SourceFetchResult(
                source = ImageSource(snapshot.data, fileSystem, cacheKey, snapshot),
                mimeType = null,
                dataSource = DataSource.DISK,
            )
        }
        val urls = if (ImageRoute.proxied(url)) {
            val (_, value) = Api.imageProxyTarget(url)
            ImageRoute.candidates(url, formEncode(value))
        } else {
            listOf(url)
        }
        val (name, value) = Api.imageProxyTarget(url)
        val (winner, winnerCandidate, winnerDirect, winnerIndex) = fetchHedged(urls, name, value)
        if (!winnerDirect) ImageRoute.ok(winnerCandidate)
        if (winnerIndex > 0) {
            ImageRoute.report("served by ${if (winnerDirect) "sndcdn" else ImageRoute.base(winnerCandidate).substringAfter("://")}")
        }
        val mime = winner.header("content-type")
        diskCache?.openEditor(cacheKey)?.let { editor ->
            try {
                fileSystem.write(editor.data) { write(winner.body) }
                editor.commit()
            } catch (e: CancellationException) {
                runCatching { editor.abort() }
                throw e
            } catch (_: Exception) {
                runCatching { editor.abort() }
            }
        }
        val source = ImageSource(Buffer().write(winner.body), fileSystem)
        return SourceFetchResult(
            source = source,
            mimeType = mime,
            dataSource = DataSource.NETWORK,
        )
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    private suspend fun fetchHedged(
        urls: List<String>,
        headerName: String,
        headerValue: String,
    ): Quad {
        if (urls.size == 1) {
            val candidate = urls[0]
            val direct = candidate == url
            val req = if (direct) {
                HttpRequest(candidate, profile = HttpProfile.IMAGE)
            } else {
                HttpRequest(candidate, headers = listOf(headerName to headerValue), profile = HttpProfile.IMAGE)
            }
            val res = try {
                withContext(IoDispatcher) { Http.execute(req) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (!direct) ImageRoute.failed(candidate, e::class.simpleName ?: "error") else report("fail ${e::class.simpleName}")
                throw (e as? IOException) ?: IOException("image unavailable")
            }
            if (res.isSuccessful && res.body.isNotEmpty()) return Quad(res, candidate, direct, 0)
            report("HTTP ${res.code} @${candidate.substringAfter("://").substringBefore('/')}")
            throw IOException("image HTTP ${res.code}")
        }
        return coroutineScope {
            val results = Channel<Outcome>(Channel.UNLIMITED)
            val jobs = ArrayList<Deferred<Unit>>(urls.size)
            var next = 0
            var inFlight = 0
            var last: Exception? = null

            fun launchNext() {
                val idx = next++
                val candidate = urls[idx]
                val direct = candidate == url
                val isLast = idx == urls.lastIndex
                val req = if (direct) {
                    HttpRequest(candidate, profile = HttpProfile.IMAGE)
                } else {
                    HttpRequest(candidate, headers = listOf(headerName to headerValue), profile = HttpProfile.IMAGE)
                }
                inFlight++
                jobs += async(IoDispatcher) {
                    try {
                        val res = Http.execute(req)
                        if (res.isSuccessful && res.body.isNotEmpty()) {
                            results.send(Outcome.Success(idx, candidate, direct, res))
                        } else {
                            results.send(Outcome.HttpFail(candidate, direct, res.code, isLast))
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        results.send(Outcome.Fail(candidate, direct, e))
                    }
                }
            }

            try {
                launchNext()
                var hedgeJob = if (next < urls.size) {
                    launch {
                        kotlinx.coroutines.delay(ImageRoute.HEDGE_DELAY_MS)
                    }
                } else null
                while (inFlight > 0 || next < urls.size) {
                    val outcome: Outcome? = if (hedgeJob != null && inFlight < 2 && next < urls.size) {
                        select {
                            results.onReceive { it }
                            hedgeJob!!.onJoin { null }
                        }
                    } else {
                        results.receive()
                    }
                    if (outcome == null) {
                        hedgeJob = null
                        if (next < urls.size && inFlight < 2) {
                            launchNext()
                            if (next < urls.size) {
                                hedgeJob = launch {
                                    kotlinx.coroutines.delay(ImageRoute.HEDGE_DELAY_MS)
                                }
                            }
                        }
                        continue
                    }
                    inFlight--
                    when (outcome) {
                        is Outcome.Success -> {
                            hedgeJob?.cancel()
                            jobs.forEach { it.cancel() }
                            return@coroutineScope Quad(outcome.response, outcome.candidate, outcome.direct, outcome.index)
                        }
                        is Outcome.HttpFail -> {
                            if (outcome.direct || !ImageRoute.failover(outcome.code) || outcome.last) {
                                report("HTTP ${outcome.code} @${outcome.candidate.substringAfter("://").substringBefore('/')}")
                                last = IOException("image HTTP ${outcome.code}")
                            } else if (outcome.code != 404) {
                                ImageRoute.failed(outcome.candidate, "HTTP ${outcome.code}")
                                last = IOException("image HTTP ${outcome.code}")
                            }
                        }
                        is Outcome.Fail -> {
                            last = outcome.error
                            if (!outcome.direct) ImageRoute.failed(outcome.candidate, outcome.error::class.simpleName ?: "error")
                            else report("fail ${outcome.error::class.simpleName}")
                        }
                    }
                    if (inFlight == 0 && next < urls.size) {
                        hedgeJob?.cancel()
                        launchNext()
                        hedgeJob = if (next < urls.size) {
                            launch {
                                kotlinx.coroutines.delay(ImageRoute.HEDGE_DELAY_MS)
                            }
                        } else null
                    }
                }
                throw (last as? IOException) ?: IOException("image unavailable")
            } finally {
                jobs.forEach { it.cancel() }
                results.close()
            }
        }
    }

    private data class Quad(val response: HttpResponse, val candidate: String, val direct: Boolean, val index: Int)

    class Factory : Fetcher.Factory<Uri> {
        override fun create(data: Uri, options: Options, imageLoader: ImageLoader): Fetcher? {
            val scheme = data.scheme ?: return null
            if (scheme != "http" && scheme != "https") return null
            val raw = data.toString()
            return ScImageFetcher(raw, options.fileSystem, imageLoader.diskCache, options.diskCacheKey ?: raw)
        }
    }
}

fun buildScImageLoader(context: coil3.PlatformContext, cacheDir: String?): ImageLoader =
    ImageLoader.Builder(context)
        .components { add(ScImageFetcher.Factory()) }
        .memoryCache {
            MemoryCache.Builder()
                .maxSizePercent(context, 0.25)
                .build()
        }
        .apply {
            if (cacheDir != null) {
                diskCache {
                    DiskCache.Builder()
                        .directory(cacheDir.toPath())
                        .maxSizeBytes(512L * 1024 * 1024)
                        .build()
                }
            }
        }
        .crossfade(120)
        .build()
